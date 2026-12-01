using System.Net;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace PhoneBox.Agent;

/// <summary>Reads Lumose using its scoped API key. Errors never contain credentials or server responses.</summary>
internal sealed class LumoseSource(HttpMessageHandler? handler = null) : IDisposable
{
    private const int MaxBytes = 1_048_576;
    private readonly HttpClient _http = new(handler ?? new HttpClientHandler { AllowAutoRedirect = false, UseCookies = false }, disposeHandler: handler is null) { Timeout = Timeout.InfiniteTimeSpan };
    private string? _brief;
    private DateTime _nextBrief = DateTime.MinValue;
    internal static bool ValidKey(string? value) => value is { Length: > 0 and <= 512 } && value.All(c => c >= 33 && c <= 126);
    public void Dispose() => _http.Dispose();

    internal async Task<GlucoseSnapshot> FetchAsync(GlucoseConfig config, CancellationToken ct)
    {
        var url = NightscoutSource.NormalUrl(config.LumoseUrl); var key = config.LumoseApiKey;
        if (url is null || !ValidKey(key)) throw new InvalidOperationException("Configure a valid Lumose address and API key");
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(ct); timeout.CancelAfter(TimeSpan.FromSeconds(20));
        var errors = new List<string>();
        var current = await ReadAsync(url, "/api/integrations/glucose/current", key!, timeout.Token, true);
        JsonNode? history = null, range = null, pump = null, events = null;
        async Task<JsonNode?> Optional(string path)
        {
            try { return await ReadAsync(url, path, key!, timeout.Token); }
            catch (OperationCanceledException) { throw; }
            catch { errors.Add("Optional Lumose data unavailable"); return null; }
        }
        history = await Optional("/api/integrations/glucose/history?minutes=360&limit=72");
        range = await Optional("/api/integrations/glucose/time-in-range?minutes=1440");
        pump = await Optional("/api/integrations/pump/status");
        events = await Optional("/api/integrations/pump/history?minutes=15&limit=20");
        if (DateTime.UtcNow >= _nextBrief)
        {
            _nextBrief = DateTime.UtcNow.AddMinutes(30);
            var briefs = await Optional("/api/ai/briefs?limit=1");
            _brief = Get(briefs, "briefs") is JsonArray list ? FirstSentence(Text(Get(list.FirstOrDefault(), "ai_summary"))) : null;
        }
        return Parse(current, history, range, pump, events, _brief, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), errors);
    }

    private async Task<JsonNode?> ReadAsync(string url, string path, string key, CancellationToken ct, bool allowNotFound = false)
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, url + path); req.Headers.Add("X-API-Key", key);
        using var response = await _http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct);
        if (allowNotFound && response.StatusCode == HttpStatusCode.NotFound) return null;
        if (!response.IsSuccessStatusCode) throw new InvalidOperationException("Lumose request failed");
        if (response.Content.Headers.ContentLength > MaxBytes) throw new InvalidDataException("Lumose response too large");
        await using var stream = await response.Content.ReadAsStreamAsync(ct); using var buffer = new MemoryStream(); var bytes = new byte[8192]; int count;
        while ((count = await stream.ReadAsync(bytes, ct)) > 0) { if (buffer.Length + count > MaxBytes) throw new InvalidDataException("Lumose response too large"); buffer.Write(bytes, 0, count); }
        try { return JsonNode.Parse(buffer.ToArray()); } catch (JsonException) { throw new InvalidDataException("Lumose returned invalid JSON"); }
    }

    internal static GlucoseSnapshot Parse(JsonNode? current, JsonNode? history, JsonNode? range, JsonNode? pump, JsonNode? events, string? brief, long now, List<string>? errors = null)
    {
        var rows = new JsonArray(); var directions = new Dictionary<string, string> { ["double_up"] = "DoubleUp", ["single_up"] = "SingleUp", ["forty_five_up"] = "FortyFiveUp", ["flat"] = "Flat", ["forty_five_down"] = "FortyFiveDown", ["single_down"] = "SingleDown", ["double_down"] = "DoubleDown" };
        void Add(JsonNode? node)
        {
            var value = Number(Get(node, "value")); var time = Time(Get(node, "reading_timestamp"));
            if (value is null || time is null) return;
            string? trend = Text(Get(node, "trend"));
            rows.Add(new JsonObject { ["sgv"] = value.Value, ["date"] = time.Value, ["direction"] = trend is not null && directions.TryGetValue(trend, out var direction) ? direction : null });
        }
        Add(current);
        if (Get(history, "readings") is JsonArray readings) foreach (var row in readings.Take(72)) Add(row);
        var baseData = NightscoutSource.Parse(rows, null, null, now, errors);
        // A 404 for current must not turn a historical reading into a current one.
        var reading = current is null || baseData.Now?.Time != Time(Get(current, "reading_timestamp")) ? null : baseData.Now;
        if (reading is not null) reading = reading with { Stale = Bool(Get(current, "is_stale")) };
        var low = Number(Get(range, "low_threshold")); var high = Number(Get(range, "high_threshold"));
        var targets = low >= 20 && high <= 1000 && low < high ? new GlucoseTargets(low.Value, high.Value) : baseData.Targets;
        var samples = Number(Get(range, "readings_count")); var below = Number(Get(range, "low_pct")); var inside = Number(Get(range, "in_range_pct")); var above = Number(Get(range, "high_pct"));
        GlucoseRange? tir = samples >= 200 && samples <= 8640 && below is >= 0 and <= 100 && inside is >= 0 and <= 100 && above is >= 0 and <= 100 && Math.Abs(below.Value + inside.Value + above.Value - 100) <= 1 ? new(below.Value, inside.Value, above.Value, (int)samples.Value) : null;
        var reservoir = Get(pump, "reservoir"); var battery = Get(pump, "battery"); var loopData = Get(pump, "loop_status");
        var r = Fresh(Get(reservoir, "timestamp"), now) ? Number(Get(reservoir, "units_remaining")) : null;
        var b = Fresh(Get(battery, "timestamp"), now) ? Number(Get(battery, "percentage")) : null;
        if (r is < 0 or > 10000) r = null;
        if (b is < 0 or > 100) b = null;
        var loop = Fresh(Get(loopData, "issued_at"), now) ? Text(Get(loopData, "state")) : null;
        if (loop is not ("looping" or "not_looping" or "failed")) loop = null;
        // COB has no source timestamp of its own in the Lumose response; do not present it as current.
        double? iob = null;
        if (Get(events, "events") is JsonArray ev) foreach (var e in ev.Take(20)) if (Fresh(Get(e, "event_timestamp"), now) && Number(Get(e, "iob_at_event")) is { } i && i is >= 0 and <= 1000) { iob = i; break; }
        return baseData with { Source = "lumose", Now = reading, Targets = targets, TimeInRange = tir, Iob = iob, Cob = null, Pump = r is null && b is null ? null : new(r, b), Loop = loop, Extras = brief is null ? null : new(null, null, brief) };
    }
    private static JsonNode? Get(JsonNode? n, string key) => n is JsonObject o ? o[key] : null;
    private static string? Text(JsonNode? n) => n is JsonValue v && v.TryGetValue<string>(out var s) ? s : null;
    private static double? Number(JsonNode? n) { if (n is not JsonValue v) return null; if (v.TryGetValue<double>(out var d) && double.IsFinite(d)) return d; if (v.TryGetValue<long>(out var l)) return l; if (v.TryGetValue<int>(out var i)) return i; return null; }
    private static bool Bool(JsonNode? n) => n is JsonValue v && v.TryGetValue<bool>(out var b) && b;
    private static long? Time(JsonNode? n) => DateTimeOffset.TryParse(Text(n), out var d) ? d.ToUnixTimeMilliseconds() : null;
    private static bool Fresh(JsonNode? n, long now) => Time(n) is { } t && t >= now - 900_000 && t <= now + 300_000;
    private static string? FirstSentence(string? text) { if (string.IsNullOrWhiteSpace(text)) return null; var s = text.Trim(); var end = s.IndexOfAny(['.', '!', '?', '\n']); if (end >= 0) s = s[..(end + 1)]; return s[..Math.Min(s.Length, 240)]; }
}
