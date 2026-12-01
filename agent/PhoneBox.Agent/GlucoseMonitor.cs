using System.Text.Json.Nodes;

namespace PhoneBox.Agent;

/// <summary>Read-only glucose snapshot, held in memory and refreshed only when a widget is enabled.</summary>
public sealed class GlucoseMonitor(ConfigStore config, ILogger<GlucoseMonitor> log) : BackgroundService
{
    internal HttpMessageHandler? Handler { get; init; }
    private volatile GlucoseSnapshot _snapshot = GlucoseSnapshot.Empty();
    private string? _connection;
    private LumoseSource? _lumose;
    private long _version = -1, _wake = -1;
    private DateTime _next = DateTime.MinValue;
    public GlucoseSnapshot Snapshot() => _snapshot;
    internal bool Shown() => config.Get().Widgets(enabledPagesOnly: true).Any(w => w.Type == "glucose");
    protected override async Task ExecuteAsync(CancellationToken ct)
    {
        while (!ct.IsCancellationRequested)
        {
            try { await TickAsync(ct); }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { return; }
            catch { log.LogWarning("Glucose refresh failed"); }
            await Task.Delay(TimeSpan.FromSeconds(5), ct);
        }
    }
    internal async Task TickAsync(CancellationToken ct)
    {
        var settings = config.Get().Glucose;
        string connection = settings.Source + "\n" + (settings.Source == "lumose" ? settings.LumoseUrl + "\n" + settings.LumoseApiKey : settings.NightscoutUrl + "\n" + settings.NightscoutToken);
        if (_connection != connection) { _connection = connection; _snapshot = GlucoseSnapshot.Empty(); _next = DateTime.MinValue; _lumose?.Dispose(); _lumose = null; }
        if (!Shown()) { _snapshot = GlucoseSnapshot.Empty(); return; }
        long version = config.Version, wake = Wake.Count;
        if (version == _version && wake == _wake && DateTime.UtcNow < _next) return;
        _version = version; _wake = wake; _next = DateTime.UtcNow.AddSeconds(60);
        if (settings.Source == "lumose" ? settings.LumoseUrl is null || settings.LumoseApiKey is null : settings.NightscoutUrl is null || settings.NightscoutToken is null) { _snapshot = GlucoseSnapshot.Empty(); return; }
        try
        {
            if (settings.Source == "lumose") { _lumose ??= new LumoseSource(Handler); _snapshot = await _lumose.FetchAsync(settings, ct); }
            else { using var source = new NightscoutSource(Handler); _snapshot = await source.FetchAsync(settings, ct); }
        }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch { _snapshot = _snapshot with { Errors = ["Glucose source unavailable; check connection and credentials"] }; }
    }
    public async Task<string> TestAsync(GlucoseConfig sent, CancellationToken ct)
    {
        if (sent.Source == "lumose")
        {
            var savedLumose = config.Get().Glucose; var lumoseUrl = NightscoutSource.NormalUrl(sent.LumoseUrl);
            var key = sent.LumoseApiKey ?? (lumoseUrl is not null && lumoseUrl == savedLumose.LumoseUrl ? savedLumose.LumoseApiKey : null);
            if (lumoseUrl is null || !LumoseSource.ValidKey(key)) return "Enter a valid Lumose address and API key";
            try { using var source = new LumoseSource(Handler); var data = await source.FetchAsync(new GlucoseConfig { LumoseUrl = lumoseUrl, LumoseApiKey = key }, ct); return data.Now is null ? "Connected; no recent readings" : $"Connected: {data.Now.Value:0.#} mg/dL"; }
            catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
            catch { return "Lumose unavailable; check connection and API key"; }
        }
        var saved = config.Get().Glucose; var url = NightscoutSource.NormalUrl(sent.NightscoutUrl);
        var token = sent.NightscoutToken ?? (url is not null && url == saved.NightscoutUrl ? saved.NightscoutToken : null);
        if (url is null || !NightscoutSource.IsAccessToken(token)) return "Enter a valid Nightscout address and subject access token";
        try { using var source = new NightscoutSource(Handler); var data = await source.FetchAsync(new GlucoseConfig { NightscoutUrl = url, NightscoutToken = token }, ct); return data.Now is null ? "Connected; no recent readings" : $"Connected: {data.Now.Value:0.#} mg/dL"; }
        catch (OperationCanceledException) when (ct.IsCancellationRequested) { throw; }
        catch { return "Nightscout unavailable; check connection and token"; }
    }
    internal static void RedactSettings(JsonObject settings)
    {
        if (settings["glucose"] is not JsonObject g) return;
        bool set = g["nightscoutToken"] is JsonValue v && v.TryGetValue<string>(out var s) && s.Length > 0;
        g.Remove("nightscoutToken"); g["tokenSet"] = set;
        bool lumoseSet = g["lumoseApiKey"] is JsonValue key && key.TryGetValue<string>(out var s2) && s2.Length > 0;
        g.Remove("lumoseApiKey"); g["lumoseKeySet"] = lumoseSet;
    }
    internal static bool KeepToken(AgentConfig? proposed, GlucoseConfig saved)
    {
        if (proposed?.Glucose is not { } g) return false;
        bool changed = false;
        if (g.NightscoutToken is null && saved.NightscoutToken is not null && NightscoutSource.NormalUrl(g.NightscoutUrl) is { } url && url == saved.NightscoutUrl) { g.NightscoutToken = saved.NightscoutToken; changed = true; }
        if (g.LumoseApiKey is null && saved.LumoseApiKey is not null && NightscoutSource.NormalUrl(g.LumoseUrl) is { } lumoseUrl && lumoseUrl == saved.LumoseUrl) { g.LumoseApiKey = saved.LumoseApiKey; changed = true; }
        return changed;
    }
    public override void Dispose() { _lumose?.Dispose(); base.Dispose(); }
    internal static bool KeepMissingSection(AgentConfig? proposed, GlucoseConfig saved, string body)
    {
        if (proposed is null) return false;
        try
        {
            using var json = System.Text.Json.JsonDocument.Parse(body);
            if (json.RootElement.ValueKind != System.Text.Json.JsonValueKind.Object ||
                json.RootElement.EnumerateObject().Any(p => p.Name.Equals("glucose", StringComparison.OrdinalIgnoreCase))) return false;
            proposed.Glucose = saved;
            return true;
        }
        catch (System.Text.Json.JsonException) { return false; }
    }
}
