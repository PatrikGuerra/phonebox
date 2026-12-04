using System.Net;
using System.Text.Json;
using System.Text.Json.Nodes;

namespace PhoneBox.Agent;

public sealed record GlucoseReading(double Value, long Time, string? Direction, double? Delta, bool Stale = false);
public sealed record GlucosePoint(long T, double V);
public sealed record GlucoseTargets(double Low, double High);
public sealed record GlucoseRange(double Low, double In, double High, int Samples);
public sealed record GlucosePump(double? Reservoir, double? Battery);
public sealed record GlucoseExtras(string? SensorAge, string? CannulaAge, string? Brief = null);
public sealed record GlucoseSnapshot(string Source, GlucoseReading? Now, IReadOnlyList<GlucosePoint> History,
    GlucoseTargets Targets, GlucoseRange? TimeInRange, double? Iob, double? Cob, GlucosePump? Pump,
    string? Loop, GlucoseExtras? Extras, long Updated, IReadOnlyList<string> Errors)
{
    public static GlucoseSnapshot Empty(params string[] errors) => new("nightscout", null, [], new(70, 180), null, null, null, null, null, null, 0, errors);
}

/// <summary>Reads only the configured Nightscout server. Credentials never enter snapshots or exceptions.</summary>
internal sealed class NightscoutSource(HttpMessageHandler? handler = null) : IDisposable
{
    private const int MaxBytes = 1_048_576;
    private readonly HttpClient _http = new(handler ?? new HttpClientHandler { AllowAutoRedirect = false, UseCookies = false }, disposeHandler: handler is null)
        { Timeout = Timeout.InfiniteTimeSpan };

    internal static string? NormalUrl(string? value)
    {
        if (string.IsNullOrWhiteSpace(value) || value.Length > 2048 || !Uri.TryCreate(value.Trim(), UriKind.Absolute, out var u)
            || u.UserInfo.Length > 0 || u.Query.Length > 0 || u.Fragment.Length > 0 || u.Host.Length == 0) return null;
        if (u.Scheme != Uri.UriSchemeHttps && !(u.Scheme == Uri.UriSchemeHttp && Local(u.Host))) return null;
        return u.GetLeftPart(UriPartial.Path).TrimEnd('/');
    }
    // Nightscout generates a subject token as up to ten word characters, a hyphen and 16 hex digits.
    internal static bool IsAccessToken(string? token) => token is not null && System.Text.RegularExpressions.Regex.IsMatch(token, @"\A[A-Za-z0-9_]{0,10}-[A-Fa-f0-9]{16}\z", System.Text.RegularExpressions.RegexOptions.CultureInvariant);
    private static bool Local(string host)
    {
        if (host.Equals("localhost", StringComparison.OrdinalIgnoreCase) || host.EndsWith(".local", StringComparison.OrdinalIgnoreCase)) return true;
        if (!IPAddress.TryParse(host, out var ip)) return false;
        if (IPAddress.IsLoopback(ip)) return true;
        if (ip.IsIPv4MappedToIPv6) ip = ip.MapToIPv4();
        var b = ip.GetAddressBytes();
        return b.Length == 4 && (b[0] == 10 || b[0] == 192 && b[1] == 168 || b[0] == 172 && b[1] >= 16 && b[1] <= 31);
    }
    internal async Task<GlucoseSnapshot> FetchAsync(GlucoseConfig config, CancellationToken cancel)
    {
        var url = NormalUrl(config.NightscoutUrl);
        if (url is null || !IsAccessToken(config.NightscoutToken)) throw new InvalidOperationException("Configure a valid Nightscout address and read-only token");
        var token = config.NightscoutToken!;
        using var timeout = CancellationTokenSource.CreateLinkedTokenSource(cancel); timeout.CancelAfter(TimeSpan.FromSeconds(20));
        var errors = new List<string>();
        var entries = await ReadAsync(url, "/api/v1/entries/sgv.json?count=288", token, timeout.Token);
        JsonNode? properties = null, status = null;
        try { properties = await ReadAsync(url, "/api/v2/properties/bgnow,delta,direction,iob,cob,pump,loop,sage,cage?", token, timeout.Token); }
        catch (Exception ex) when (ex is not OperationCanceledException) { errors.Add("Optional Nightscout properties unavailable"); }
        try { status = await ReadAsync(url, "/api/v1/status.json?", token, timeout.Token); }
        catch (Exception ex) when (ex is not OperationCanceledException) { errors.Add("Nightscout targets unavailable; defaults used"); }
        return Parse(entries, properties, status, DateTimeOffset.UtcNow.ToUnixTimeMilliseconds(), errors);
    }
    private async Task<JsonNode?> ReadAsync(string url, string path, string token, CancellationToken ct)
    {
        using var req = new HttpRequestMessage(HttpMethod.Get, url + path + (path.EndsWith('?') ? "" : "&") + "token=" + Uri.EscapeDataString(token));
        using var response = await _http.SendAsync(req, HttpCompletionOption.ResponseHeadersRead, ct);
        if (!response.IsSuccessStatusCode) throw new InvalidOperationException(response.StatusCode is HttpStatusCode.Unauthorized or HttpStatusCode.Forbidden ? "Nightscout rejected the token" : "Nightscout request failed");
        if (response.Content.Headers.ContentLength > MaxBytes) throw new InvalidDataException("Nightscout response too large");
        await using var stream = await response.Content.ReadAsStreamAsync(ct); using var buffer = new MemoryStream(); var bytes = new byte[8192]; int count;
        while ((count = await stream.ReadAsync(bytes, ct)) > 0) { if (buffer.Length + count > MaxBytes) throw new InvalidDataException("Nightscout response too large"); buffer.Write(bytes, 0, count); }
        try { return JsonNode.Parse(buffer.ToArray()); } catch (JsonException) { throw new InvalidDataException("Nightscout returned invalid JSON"); }
    }
    internal static GlucoseSnapshot Parse(JsonNode? entries, JsonNode? properties, JsonNode? status, long now, List<string>? errors = null)
    {
        if (entries is not JsonArray array) throw new InvalidDataException("Nightscout returned no reading list");
        var points = new List<(long Time, double Value, string? Direction)>();
        foreach (var item in array)
        {
            if (item is not JsonObject o) continue;
            var value = Number(o["sgv"]); var timestamp = Number(o["date"]);
            if (value is null || value < 20 || value > 1000 || timestamp is null || timestamp < 1 || timestamp > now + 300_000 || timestamp < now - 86_400_000) continue;
            points.Add(((long)timestamp.Value, value.Value, Text(o["direction"])));
        }
        points = points.OrderByDescending(x => x.Time).DistinctBy(x => x.Time).Take(288).ToList();
        var thresholds = Get(Get(status, "settings"), "thresholds");
        var low = Number(Get(thresholds, "bgTargetBottom")) ?? 70; var high = Number(Get(thresholds, "bgTargetTop")) ?? 180;
        if (low < 20 || high > 1000 || low >= high) { low = 70; high = 180; }
        var target = new GlucoseTargets(low, high); GlucoseRange? range = null;
        if (points.Count >= 200 && points[0].Time - points[^1].Time >= 64_800_000) range = new(100.0 * points.Count(x => x.Value < low) / points.Count, 100.0 * points.Count(x => x.Value >= low && x.Value <= high) / points.Count, 100.0 * points.Count(x => x.Value > high) / points.Count, points.Count);
        var last = points.FirstOrDefault();
        string? direction = last.Direction;
        if (direction is not ("DoubleUp" or "SingleUp" or "FortyFiveUp" or "Flat" or "FortyFiveDown" or "SingleDown" or "DoubleDown")) direction = null;
        // Never use a delta attached to a different reading.
        double? delta = points.Count > 1 && last.Time - points[1].Time <= 900_000 ? last.Value - points[1].Value : null;
        GlucoseReading? reading = points.Count == 0 ? null : new(last.Value, last.Time, direction, delta);
        var history = points.Where(x => x.Time >= now - 21_600_000).Reverse().Select(x => new GlucosePoint(x.Time, x.Value)).ToArray();
        var iobData = Get(properties, "iob"); var cobData = Get(properties, "cob"); var pumpData = Get(properties, "pump"); var loopData = Get(properties, "loop");
        // Optional clinical data is shown only when its own source timestamp is recent.
        var iob = Fresh(iobData, now) ? Number(Get(iobData, "iob")) : null; var cob = Fresh(cobData, now) ? Number(Get(cobData, "cob")) : null;
        var reservoir = Fresh(pumpData, now) ? Number(Get(pumpData, "reservoir")) : null; var battery = Fresh(pumpData, now) ? Number(Get(Get(pumpData, "battery"), "percent")) : null;
        var pump = reservoir is null && battery is null ? null : new GlucosePump(reservoir, battery);
        string? loop = Fresh(loopData, now) ? Text(Get(loopData, "status")) : null; if (loop is { Length: > 64 }) loop = null;
        var sensor = Age(Get(Get(properties, "sage"), "display")); var cannula = Age(Get(Get(properties, "cage"), "display"));
        return new("nightscout", reading, history, target, range, iob, cob, pump, loop,
            sensor is null && cannula is null ? null : new(sensor, cannula), now, errors ?? []);
    }
    private static bool Fresh(JsonNode? n, long now)
    {
        var stamp = Number(Get(n, "mills"));
        if (stamp is null && DateTimeOffset.TryParse(Text(Get(n, "timestamp")) ?? Text(Get(n, "clock")), out var parsed)) stamp = parsed.ToUnixTimeMilliseconds();
        return stamp is { } t && t >= now - 900_000 && t <= now + 300_000;
    }
    private static JsonNode? Get(JsonNode? n, string key) => n is JsonObject o ? o[key] : null;
    public void Dispose() => _http.Dispose();
    private static string? Age(JsonNode? n) { var s = Text(n)?.Trim(); return s is { Length: > 0 and <= 32 } && s != "n/a" ? s : null; }
    private static string? Text(JsonNode? n) => n is JsonValue v && v.TryGetValue<string>(out var s) ? s : null;
    private static double? Number(JsonNode? n)
    {
        if (n is not JsonValue v) return null;
        if (v.TryGetValue<double>(out var d)) return double.IsFinite(d) ? d : null;
        if (v.TryGetValue<long>(out var l)) return l;
        if (v.TryGetValue<int>(out var i)) return i;
        if (v.TryGetValue<decimal>(out var dec)) return (double)dec;
        return null;
    }
}
