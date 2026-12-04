using System.Net;
using System.Text;
using System.Text.Json.Nodes;
using Xunit;

namespace PhoneBox.Agent.Tests;

public sealed class NightscoutSourceTests
{
    [Theory]
    [InlineData("https://example.org", true)]
    [InlineData("http://192.168.1.3:8080", true)]
    [InlineData("http://127.0.0.1:8080", true)]
    [InlineData("http://myhost.local", true)]
    [InlineData("http://example.org", false)]
    [InlineData("https://user:pass@example.org", false)]
    [InlineData("https://example.org/?token=secret", false)]
    [InlineData("file:///tmp/x", false)]
    public void ValidatesConnectionUrl(string url, bool valid) => Assert.Equal(valid, NightscoutSource.NormalUrl(url) is not null);

    [Theory]
    [InlineData("reader-abcdef0123456789", true)]
    [InlineData("admin-password-secret", false)]
    [InlineData("reader-zzzzzzzzzzzzzzzz", false)]
    public void AcceptsOnlySubjectTokenShape(string token, bool valid) => Assert.Equal(valid, NightscoutSource.IsAccessToken(token));

    [Fact]
    public void ParsesRecentReadingsSortsAndDoesNotInventStaleDelta()
    {
        const long now = 1796000000000;
        var entries = JsonNode.Parse($$"""[{"sgv":120,"date":{{now-300000}},"direction":"Flat"},{"sgv":130,"date":{{now}},"direction":"SingleUp"},{"sgv":9999,"date":{{now}}}]""");
        var result = NightscoutSource.Parse(entries, null, null, now);
        Assert.Equal(130, result.Now!.Value); Assert.Equal(10, result.Now.Delta); Assert.Equal("SingleUp", result.Now.Direction);
        Assert.Equal(2, result.History.Count); Assert.Null(result.TimeInRange);
        var single = NightscoutSource.Parse(JsonNode.Parse($$"""[{"sgv":120,"date":{{now-3600000}}}]"""), null, null, now);
        Assert.Null(single.Now!.Delta); Assert.True(now - single.Now.Time > 900000);
        Assert.Null(NightscoutSource.Parse(new JsonArray(), null, null, now).Now);
    }

    [Fact]
    public void TimeInRangeRequiresCoverageAndUsesServerTargets()
    {
        const long now = 1796000000000;
        var rows = new JsonArray();
        for (int i = 0; i < 288; i++) rows.Add(new JsonObject { ["sgv"] = i < 20 ? 65 : i < 40 ? 190 : 120, ["date"] = now - i * 300000L });
        var result = NightscoutSource.Parse(rows, null, JsonNode.Parse("""{"settings":{"thresholds":{"bgTargetBottom":70,"bgTargetTop":180}}}"""), now);
        Assert.Equal(288, result.TimeInRange!.Samples);
        Assert.Equal(100.0 * 248 / 288, result.TimeInRange.In, 5);
    }

    [Fact]
    public void BadOrMissingPluginsDoNotBreakReadings()
    {
        const long now = 1796000000000;
        var reading = JsonNode.Parse($$"""[{"sgv":120,"date":{{now}}}]""");
        var result = NightscoutSource.Parse(reading, JsonNode.Parse("""{"pump":"unknown","iob":null,"sage":null}"""), null, now);
        Assert.Equal(120, result.Now!.Value); Assert.Null(result.Iob); Assert.Null(result.Pump); Assert.Null(result.Extras);
    }

    [Fact]
    public void OptionalClinicalDataMustHaveRecentTimestamp()
    {
        const long now = 1796000000000;
        var readings = JsonNode.Parse($$"""[{"sgv":120,"date":{{now}}}]""");
        var props = new JsonObject { ["iob"] = new JsonObject { ["iob"] = 1.2, ["mills"] = now - 60000 }, ["cob"] = new JsonObject { ["cob"] = 12, ["mills"] = now - 3600000 }, ["pump"] = new JsonObject { ["reservoir"] = 90 } };
        var result = NightscoutSource.Parse(readings, props, null, now);
        Assert.Equal(1.2, result.Iob); Assert.Null(result.Cob); Assert.Null(result.Pump);
    }

    private sealed class Fake : HttpMessageHandler
    {
        public List<string> Paths { get; } = [];
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage request, CancellationToken ct)
        {
            Paths.Add(request.RequestUri!.PathAndQuery);
            var body = request.RequestUri.AbsolutePath.Contains("entries") ? "[]" : "{}";
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(body, Encoding.UTF8, "application/json") });
        }
    }
    [Fact]
    public async Task FetchUsesOnlyThreeReadRequestsAndDoesNotReturnToken()
    {
        const string token = "readable-abcdef0123456789"; var fake = new Fake();
        using var source = new NightscoutSource(fake);
        var data = await source.FetchAsync(new GlucoseConfig { NightscoutUrl = "https://nightscout.example", NightscoutToken = token }, CancellationToken.None);
        Assert.Equal(3, fake.Paths.Count); Assert.All(fake.Paths, p => Assert.Contains("token=", p));
        Assert.DoesNotContain(token, System.Text.Json.JsonSerializer.Serialize(data));
    }
    [Fact]
    public void TokenIsWriteOnlyAndOnlyPreservedForSameServer()
    {
        var redacted = JsonNode.Parse("""{"glucose":{"nightscoutUrl":"https://example.org","nightscoutToken":"secret"}}""")!.AsObject();
        GlucoseMonitor.RedactSettings(redacted); Assert.Null(redacted["glucose"]!["nightscoutToken"]); Assert.True(redacted["glucose"]!["tokenSet"]!.GetValue<bool>());
        var saved = new GlucoseConfig { NightscoutUrl = "https://example.org", NightscoutToken = "secret" };
        var proposed = new AgentConfig { Glucose = new GlucoseConfig { NightscoutUrl = "https://example.org" } };
        Assert.True(GlucoseMonitor.KeepToken(proposed, saved)); Assert.Equal("secret", proposed.Glucose.NightscoutToken);
        proposed.Glucose = new GlucoseConfig { NightscoutUrl = "https://other.example" };
        Assert.False(GlucoseMonitor.KeepToken(proposed, saved));
    }
    [Fact]
    public void OlderSettingsClientsPreserveMissingGlucoseSection()
    {
        var saved = new GlucoseConfig { NightscoutUrl = "https://example.org", NightscoutToken = "reader-abcdef0123456789" };
        var proposed = new AgentConfig();
        Assert.True(GlucoseMonitor.KeepMissingSection(proposed, saved, "{\"pages\":[]}"));
        Assert.Equal(saved.NightscoutToken, proposed.Glucose.NightscoutToken);
        Assert.False(GlucoseMonitor.KeepMissingSection(proposed, saved, "{\"Glucose\":{}}"));
        Assert.False(GlucoseMonitor.KeepMissingSection(proposed, saved, "not json"));
    }
}
