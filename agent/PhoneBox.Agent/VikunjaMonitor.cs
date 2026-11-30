using System.Net;
using System.Net.Http.Headers;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace PhoneBox.Agent;

public sealed record VikunjaTask(long Id, string Title, string? Project, long? ProjectId, long? Due, int Priority, double PercentDone);

public sealed record VikunjaSnapshot(IReadOnlyList<VikunjaTask> Tasks, long Updated, string? Error);

/// <summary>
/// Open tasks from a Vikunja server (<see cref="AgentConfig.Vikunja"/>) for the Vikunja widget. Fetched every 5 minutes,
/// right after a settings change and on /api/refresh, and only while an enabled page shows the widget. The address and
/// token stay on this computer: the phone gets titles, projects, due dates, priorities and progress.
/// </summary>
public sealed class VikunjaMonitor(ConfigStore config, ILogger<VikunjaMonitor> log) : BackgroundService
{
    internal const string WidgetType = "vikunja";
    internal const int MaxTasks = 100, MaxTitle = 200, MaxBytes = 4 << 20;
    private const string OpenTasks = "?filter=done%3Dfalse&sort_by=due_date&order_by=asc&per_page=100";
    private static readonly TimeSpan Every = TimeSpan.FromMinutes(5);

    /// <summary>Test seam: the HTTP handler behind every request.</summary>
    internal HttpMessageHandler? Handler { get; init; }
    private HttpClient? _http;
    private HttpClient Http => _http ??= new HttpClient(Handler ?? new HttpClientHandler(), disposeHandler: Handler is null) { Timeout = TimeSpan.FromSeconds(15) };

    private volatile VikunjaSnapshot _snap = new([], 0, null);
    private long _version = -1, _wake = -1;
    private DateTime _next = DateTime.MinValue;

    public VikunjaSnapshot Snapshot() => _snap;

    /// <summary>Tasks are fetched only while an enabled page (or an enabled Smart Stack child) shows the widget.</summary>
    public bool Shown() => config.Get().Widgets(enabledPagesOnly: true).Any(w => w.Type == WidgetType);

    /// <summary>Marking a task done writes to Vikunja: only with a widget's "control" option on (off by default).</summary>
    public bool DoneAllowed() => config.Get().Widgets(enabledPagesOnly: true).Any(w => w.Type == WidgetType && w.Bool("control") == true);

    public bool Configured() => config.Get().Vikunja is { Url: not null, Token: not null };

    protected override async Task ExecuteAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try { await TickAsync(ct); }
            catch (Exception ex) when (!ct.IsCancellationRequested) { log.LogWarning("vikunja: {Msg}", ex.Message); }
            await Task.Delay(TimeSpan.FromSeconds(5), ct);
        }
    }

    /// <summary>Fetches when due, after any settings change, or after /api/refresh; nothing while no page shows the widget.</summary>
    internal async Task TickAsync(CancellationToken ct)
    {
        if (!Shown()) return;
        long version = config.Version, wake = Wake.Count;
        if (version == _version && wake == _wake && DateTime.UtcNow < _next) return;
        _version = version; _wake = wake; _next = DateTime.UtcNow + Every;
        var settings = config.Get().Vikunja;
        if (settings.Url is null || settings.Token is null) { _snap = new([], 0, null); return; }
        try { _snap = new(await FetchAsync(settings, ct), DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), null); }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch (Exception ex) { _snap = _snap with { Error = Redact(UserError(ex), settings.Token) }; } // keeps the last good list
    }

    /// <summary>Open tasks, with project names; Vikunja 1.0 lists them at /tasks, older versions at /tasks/all.</summary>
    internal async Task<List<VikunjaTask>> FetchAsync(VikunjaConfig settings, CancellationToken ct)
    {
        var res = await SendAsync(settings, HttpMethod.Get, "/tasks" + OpenTasks, null, ct);
        if (res.StatusCode is HttpStatusCode.NotFound or HttpStatusCode.MethodNotAllowed)
        {
            res.Dispose();
            res = await SendAsync(settings, HttpMethod.Get, "/tasks/all" + OpenTasks, null, ct);
        }
        JsonNode? list;
        using (res) list = await ReadJson(res, ct);
        var projects = new Dictionary<long, string>();
        try
        {
            using var p = await SendAsync(settings, HttpMethod.Get, "/projects?per_page=200", null, ct);
            if (await ReadJson(p, ct) is JsonArray all)
                foreach (var n in all)
                    if (n is JsonObject o && Long(o["id"]) is { } id && Text(o["title"]) is { Length: > 0 } title) projects[id] = Cut(title.Trim(), 80);
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch (Exception ex) { log.LogDebug("vikunja projects: {Msg}", Redact(ex.Message, settings.Token!)); } // the tasks still show, without project names
        return ParseTasks(list, projects);
    }

    internal static List<VikunjaTask> ParseTasks(JsonNode? list, IReadOnlyDictionary<long, string> projects)
    {
        if (list is not JsonArray all) throw new InvalidDataException("Vikunja sent no task list");
        var tasks = new List<VikunjaTask>();
        foreach (var n in all)
        {
            if (n is not JsonObject t || Long(t["id"]) is not { } id || t["done"] is JsonValue d && d.GetValueKind() == JsonValueKind.True) continue;
            if (Text(t["title"])?.Trim() is not { Length: > 0 } title) continue;
            var projectId = Long(t["project_id"]);
            tasks.Add(new(id, Cut(title, MaxTitle), projectId is { } p && projects.TryGetValue(p, out var name) ? name : null, projectId,
                Due(Text(t["due_date"])), (int)Math.Clamp(Long(t["priority"]) ?? 0, 0, 5), Math.Clamp(Number(t["percent_done"]) ?? 0, 0, 1)));
            if (tasks.Count >= MaxTasks) break;
        }
        // soonest due first, then the ones without a date (Vikunja sorts its empty date, year 1, first)
        return tasks.OrderBy(t => t.Due is null).ThenBy(t => t.Due ?? 0).ToList();
    }

    /// <summary>Marks a listed task done. Vikunja's update writes the whole task, so it is read first and sent back with done set.</summary>
    public async Task<string?> DoneAsync(long id, CancellationToken ct)
    {
        if (!DoneAllowed()) return "Marking tasks done is off: turn on \"Mark tasks done from the phone\" in the Vikunja widget's settings";
        if (!_snap.Tasks.Any(t => t.Id == id)) return "That task is not in the list any more";
        var settings = config.Get().Vikunja;
        if (settings.Url is null || settings.Token is null) return "Vikunja is not set up";
        try
        {
            JsonNode? task;
            using (var get = await SendAsync(settings, HttpMethod.Get, $"/tasks/{id}", null, ct)) task = await ReadJson(get, ct);
            if (task is not JsonObject body || Long(body["id"]) != id) return "Vikunja sent no task";
            body["done"] = true;
            using var post = await SendAsync(settings, HttpMethod.Post, $"/tasks/{id}", body.ToJsonString(), ct);
            await ReadJson(post, ct);
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch (Exception ex) { return Redact(UserError(ex), settings.Token); }
        _snap = _snap with { Tasks = _snap.Tasks.Where(t => t.Id != id).ToList() };
        _next = DateTime.MinValue; // read the list again soon, as Vikunja now has it
        return null;
    }

    /// <summary>Settings › Test, for possibly unsaved settings. The stored token is used only for the address it was saved for.</summary>
    public async Task<string> TestAsync(VikunjaConfig sent, CancellationToken ct)
    {
        var stored = config.Get().Vikunja;
        var test = new VikunjaConfig { Url = NormalUrl(sent.Url), Token = string.IsNullOrWhiteSpace(sent.Token) ? null : sent.Token.Trim() };
        if (sent.Token is null && test.Url == stored.Url) test.Token = stored.Token;
        if (test.Url is null) return "Enter the Vikunja address";
        if (test.Token is null) return "Enter an API token";
        try { return $"Connected: {(await FetchAsync(test, ct)).Count} open tasks"; }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch (Exception ex) { return Redact(UserError(ex), test.Token); }
    }

    private async Task<HttpResponseMessage> SendAsync(VikunjaConfig settings, HttpMethod method, string path, string? json, CancellationToken ct)
    {
        if (!Uri.TryCreate(settings.Url + "/api/v1" + path, UriKind.Absolute, out var uri) || uri.Scheme is not ("http" or "https"))
            throw new InvalidDataException("The Vikunja address must start with http:// or https://");
        var req = new HttpRequestMessage(method, uri);
        req.Headers.Authorization = new AuthenticationHeaderValue("Bearer", settings.Token);
        if (json is not null) req.Content = new StringContent(json, Encoding.UTF8, "application/json");
        return await Http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct);
    }

    private static async Task<JsonNode?> ReadJson(HttpResponseMessage res, CancellationToken ct)
    {
        if (!res.IsSuccessStatusCode)
            throw new HttpRequestException(res.StatusCode is HttpStatusCode.Unauthorized or HttpStatusCode.Forbidden ? "Vikunja rejected the token" : $"Vikunja answered {(int)res.StatusCode}");
        await using var stream = await res.Content.ReadAsStreamAsync(ct);
        using var buffer = new MemoryStream();
        var chunk = new byte[81920];
        int n;
        while ((n = await stream.ReadAsync(chunk, ct)) > 0)
        {
            if (buffer.Length + n > MaxBytes) throw new InvalidDataException("Vikunja's answer is too large");
            buffer.Write(chunk, 0, n);
        }
        try { return JsonNode.Parse(buffer.ToArray()); }
        catch (JsonException) { throw new InvalidDataException("Vikunja's answer is not JSON (check the address)"); }
    }

    /// <summary>Trimmed, without a trailing slash or a pasted /api/v1; null when empty.</summary>
    internal static string? NormalUrl(string? url)
    {
        if (string.IsNullOrWhiteSpace(url)) return null;
        var u = url.Trim().TrimEnd('/');
        if (u.EndsWith("/api/v1", StringComparison.OrdinalIgnoreCase)) u = u[..^7].TrimEnd('/');
        return u.Length == 0 ? null : u;
    }

    internal static string UserError(Exception ex) => ex is TaskCanceledException ? "No answer from Vikunja (check the address)" : ex.Message;

    internal static string Redact(string message, string? token) => string.IsNullOrEmpty(token) ? message : message.Replace(token, "[redacted]", StringComparison.Ordinal);

    /// <summary>The settings page may write the token but never read it: it gets "tokenSet" instead.</summary>
    internal static void RedactSettings(JsonObject settings)
    {
        if (settings["vikunja"] is not JsonObject v) return;
        var set = v["token"] is JsonValue t && t.TryGetValue<string>(out var s) && s.Length > 0;
        v.Remove("token");
        v["tokenSet"] = set;
    }

    /// <summary>A save without a token (the page never had it) keeps the stored one, for the same address only; "" clears it.</summary>
    internal static bool KeepToken(AgentConfig? proposed, VikunjaConfig stored)
    {
        if (proposed?.Vikunja is not { Token: null } v || stored.Token is null || NormalUrl(v.Url) != stored.Url) return false;
        v.Token = stored.Token;
        return true;
    }

    private static long? Due(string? iso) =>
        DateTimeOffset.TryParse(iso, System.Globalization.CultureInfo.InvariantCulture, System.Globalization.DateTimeStyles.AssumeUniversal, out var d) && d.Year > 1
            ? d.ToUnixTimeMilliseconds() : null; // Vikunja's "no date" is 0001-01-01T00:00:00Z

    private static string Cut(string s, int max) => s.Length <= max ? s : s[..max];
    private static string? Text(JsonNode? n) => n is JsonValue v && v.GetValueKind() == JsonValueKind.String ? v.GetValue<string>() : null;
    private static long? Long(JsonNode? n) => n is JsonValue v && v.GetValueKind() == JsonValueKind.Number && v.TryGetValue<long>(out var l) ? l : null;
    private static double? Number(JsonNode? n) => n is JsonValue v && v.GetValueKind() == JsonValueKind.Number && v.TryGetValue<double>(out var d) && double.IsFinite(d) ? d : null;
}
