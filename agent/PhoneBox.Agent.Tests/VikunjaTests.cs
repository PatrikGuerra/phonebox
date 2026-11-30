using System.Net;
using System.Text;
using System.Text.Json.Nodes;
using Microsoft.Extensions.Logging.Abstractions;
using Xunit;

namespace PhoneBox.Agent.Tests;

public sealed class VikunjaTests : IDisposable
{
    private const string Token = "tk_SECRET123";
    private readonly string _dir = Path.Combine(Path.GetTempPath(), "phonebox-vikunja-" + Guid.NewGuid().ToString("N"));

    public VikunjaTests() => Directory.CreateDirectory(_dir);
    public void Dispose() { try { Directory.Delete(_dir, true); } catch (IOException) { } }

    private sealed class Fake(Func<HttpRequestMessage, HttpResponseMessage> respond) : HttpMessageHandler
    {
        public List<(HttpMethod Method, string Path, string? Auth, string? Body)> Seen { get; } = [];
        protected override async Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            var body = request.Content is null ? null : await request.Content.ReadAsStringAsync(ct);
            lock (Seen) Seen.Add((request.Method, request.RequestUri!.PathAndQuery, request.Headers.Authorization?.ToString(), body));
            return respond(request);
        }
    }

    private static HttpResponseMessage Json(string json, HttpStatusCode code = HttpStatusCode.OK) => new(code) { Content = new StringContent(json, Encoding.UTF8, "application/json") };

    private const string Tasks = """
        [{"id":1,"title":"No date","project_id":2,"due_date":"0001-01-01T00:00:00Z","priority":9,"percent_done":0.5,"done":false},
         {"id":2,"title":"Soon","project_id":2,"due_date":"2030-01-02T10:00:00Z","priority":3,"done":false},
         {"id":3,"title":"Done already","due_date":"2030-01-01T00:00:00Z","done":true},
         {"id":4,"title":"  ","done":false},
         {"id":5,"title":"Sooner","project_id":99,"due_date":"2030-01-01T10:00:00Z","priority":-1}]
        """;

    private ConfigStore Store(bool widget = true, bool control = false, string url = "http://vk.local:3456/")
    {
        var path = Path.Combine(_dir, "config.json");
        var options = control ? ""","options":{"control":true}""" : "";
        var widgets = widget ? $$"""[{"id":"w","type":"vikunja","x":0,"y":0,"w":4,"h":3{{options}}}]""" : "[]";
        File.WriteAllText(path, $$"""{"vikunja":{"url":"{{url}}","token":"{{Token}}"},"pages":[{"id":"p","title":"P","enabled":true,"widgets":{{widgets}}}]}""");
        return new ConfigStore(path);
    }

    private static Fake Server(bool oldApi = false) => new(req => Respond(req, oldApi));

    private static HttpResponseMessage Respond(HttpRequestMessage req, bool oldApi)
    {
        var path = req.RequestUri!.AbsolutePath;
        if (path == "/api/v1/projects") return Json("""[{"id":2,"title":"Home"}]""");
        if (path == "/api/v1/tasks") return oldApi ? Json("{}", HttpStatusCode.NotFound) : Json(Tasks);
        if (path == "/api/v1/tasks/all") return Json(Tasks);
        if (path == "/api/v1/tasks/2" && req.Method == HttpMethod.Get) return Json("""{"id":2,"title":"Soon","description":"keep me","done":false}""");
        if (path == "/api/v1/tasks/2" && req.Method == HttpMethod.Post) return Json("""{"id":2,"done":true}""");
        return Json("{}", HttpStatusCode.NotFound);
    }

    [Fact]
    public void ParsesOpenTasksWithEmptyDatesClampedPrioritiesAndProjectNames()
    {
        var tasks = VikunjaMonitor.ParseTasks(JsonNode.Parse(Tasks), new Dictionary<long, string> { [2] = "Home" });
        Assert.Equal(new long[] { 5, 2, 1 }, tasks.Select(t => t.Id)); // soonest first, no date last; done and empty titles skipped
        var none = tasks.Single(t => t.Id == 1);
        Assert.Null(none.Due);
        Assert.Equal(5, none.Priority);
        Assert.Equal(0.5, none.PercentDone);
        Assert.Equal("Home", none.Project);
        Assert.Equal(0, tasks.Single(t => t.Id == 5).Priority);
        Assert.Null(tasks.Single(t => t.Id == 5).Project);
        Assert.Equal(DateTimeOffset.Parse("2030-01-01T10:00:00Z").ToUnixTimeMilliseconds(), tasks[0].Due);
    }

    [Fact]
    public void ATaskListThatIsNotAListIsAnError() =>
        Assert.Throws<InvalidDataException>(() => VikunjaMonitor.ParseTasks(JsonNode.Parse("""{"message":"x"}"""), new Dictionary<long, string>()));

    [Theory]
    [InlineData(false)]
    [InlineData(true)]
    public async Task ReadsTheTasksWithTheTokenAndFallsBackToTheOldPath(bool oldApi)
    {
        var server = Server(oldApi);
        var vikunja = new VikunjaMonitor(Store(), NullLogger<VikunjaMonitor>.Instance) { Handler = server };
        await vikunja.TickAsync(CancellationToken.None);
        var snap = vikunja.Snapshot();
        Assert.Null(snap.Error);
        Assert.Equal(3, snap.Tasks.Count);
        Assert.All(server.Seen, s => Assert.Equal("Bearer " + Token, s.Auth));
        Assert.Contains(server.Seen, s => s.Path.StartsWith(oldApi ? "/api/v1/tasks/all?" : "/api/v1/tasks?", StringComparison.Ordinal) && s.Path.Contains("filter=done%3Dfalse"));
    }

    [Fact]
    public async Task NothingIsFetchedWithoutAWidgetOnAnEnabledPage()
    {
        var server = Server();
        var vikunja = new VikunjaMonitor(Store(widget: false), NullLogger<VikunjaMonitor>.Instance) { Handler = server };
        await vikunja.TickAsync(CancellationToken.None);
        Assert.Empty(server.Seen);
    }

    [Fact]
    public async Task ErrorsNeverCarryTheTokenAndKeepTheLastGoodList()
    {
        var fail = false;
        var server = new Fake(req => fail ? throw new HttpRequestException("refused for " + Token) : Respond(req, false));
        var store = Store();
        var vikunja = new VikunjaMonitor(store, NullLogger<VikunjaMonitor>.Instance) { Handler = server };
        await vikunja.TickAsync(CancellationToken.None);
        fail = true;
        Wake.Now();
        await vikunja.TickAsync(CancellationToken.None);
        var snap = vikunja.Snapshot();
        Assert.Equal(3, snap.Tasks.Count);
        Assert.NotNull(snap.Error);
        Assert.DoesNotContain(Token, snap.Error);
        Assert.Contains("[redacted]", snap.Error);
    }

    [Fact]
    public async Task DoneIsRefusedWithoutTheControlOption()
    {
        var server = Server();
        var vikunja = new VikunjaMonitor(Store(control: false), NullLogger<VikunjaMonitor>.Instance) { Handler = server };
        await vikunja.TickAsync(CancellationToken.None);
        Assert.NotNull(await vikunja.DoneAsync(2, CancellationToken.None));
        Assert.DoesNotContain(server.Seen, s => s.Method == HttpMethod.Post);
    }

    [Fact]
    public async Task DoneReadsTheWholeTaskAndSendsItBackDone()
    {
        var server = Server();
        var vikunja = new VikunjaMonitor(Store(control: true), NullLogger<VikunjaMonitor>.Instance) { Handler = server };
        await vikunja.TickAsync(CancellationToken.None);
        Assert.NotNull(await vikunja.DoneAsync(42, CancellationToken.None)); // not in the list
        Assert.Null(await vikunja.DoneAsync(2, CancellationToken.None));
        var post = Assert.Single(server.Seen, s => s.Method == HttpMethod.Post);
        Assert.Equal("/api/v1/tasks/2", post.Path);
        var sent = JsonNode.Parse(post.Body!)!;
        Assert.True(sent["done"]!.GetValue<bool>());
        Assert.Equal("keep me", sent["description"]!.GetValue<string>());
        Assert.DoesNotContain(vikunja.Snapshot().Tasks, t => t.Id == 2);
    }

    [Fact]
    public void SettingsNeverReadTheTokenAndASaveWithoutOneKeepsItForTheSameAddress()
    {
        var settings = JsonNode.Parse($$$"""{"vikunja":{"url":"http://vk.local","token":"{{{Token}}}"}}""")!.AsObject();
        VikunjaMonitor.RedactSettings(settings);
        Assert.DoesNotContain(Token, settings.ToJsonString());
        Assert.True(settings["vikunja"]!["tokenSet"]!.GetValue<bool>());

        var stored = new VikunjaConfig { Url = "http://vk.local", Token = Token };
        var same = new AgentConfig { Vikunja = new() { Url = "http://vk.local/api/v1/" } };
        Assert.True(VikunjaMonitor.KeepToken(same, stored));
        Assert.Equal(Token, same.Vikunja.Token);
        var elsewhere = new AgentConfig { Vikunja = new() { Url = "http://evil.example" } };
        Assert.False(VikunjaMonitor.KeepToken(elsewhere, stored));
        Assert.Null(elsewhere.Vikunja.Token);
        var cleared = new AgentConfig { Vikunja = new() { Url = "http://vk.local", Token = "" } };
        Assert.False(VikunjaMonitor.KeepToken(cleared, stored));
    }

    [Fact]
    public async Task TheTestUsesTheStoredTokenOnlyForTheStoredAddress()
    {
        var server = Server();
        var vikunja = new VikunjaMonitor(Store(url: "http://vk.local:3456"), NullLogger<VikunjaMonitor>.Instance) { Handler = server };
        Assert.StartsWith("Connected: 3", await vikunja.TestAsync(new VikunjaConfig { Url = "http://vk.local:3456/" }, CancellationToken.None));
        Assert.Equal("Enter an API token", await vikunja.TestAsync(new VikunjaConfig { Url = "http://other.local" }, CancellationToken.None));
        Assert.DoesNotContain(server.Seen, s => s.Path.Contains("other", StringComparison.Ordinal));
    }

    [Theory]
    [InlineData(" http://vk.local:3456/ ", "http://vk.local:3456")]
    [InlineData("https://tasks.example.com/api/v1/", "https://tasks.example.com")]
    [InlineData("  ", null)]
    public void NormalizesTheAddress(string url, string? expected) => Assert.Equal(expected, VikunjaMonitor.NormalUrl(url));
}
