using System.Net;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using PhoneBox.Agent;
using Xunit;

public class LumoseSourceTests
{
    private const long Now = 1796000000000;
    private static string Stamp(long time) => DateTimeOffset.FromUnixTimeMilliseconds(time).ToString("O");

    [Fact]
    public void ParsesRealSchemasAndSuppressesStalePumpFields()
    {
        var current = JsonNode.Parse($$$"""{"value":128,"trend":"forty_five_up","reading_timestamp":"{{{Stamp(Now)}}}","is_stale":true}""");
        var history = JsonNode.Parse($$$"""{"readings":[{"value":122,"reading_timestamp":"{{{Stamp(Now-300000)}}}"}]}""");
        var range = JsonNode.Parse("""{"low_pct":5,"in_range_pct":80,"high_pct":15,"readings_count":288,"low_threshold":70,"high_threshold":180}""");
        var pump = JsonNode.Parse($$$"""{"reservoir":{"units_remaining":84,"timestamp":"{{{Stamp(Now-60000)}}}"},"battery":{"percentage":62,"timestamp":"{{{Stamp(Now-3600000)}}}"},"cob_grams":12,"loop_status":{"state":"looping","issued_at":"{{{Stamp(Now)}}}"}}""");
        var events = JsonNode.Parse($$$"""{"events":[{"iob_at_event":1.2,"event_timestamp":"{{{Stamp(Now-60000)}}}"}]}""");
        var result = LumoseSource.Parse(current, history, range, pump, events, "AI example.", Now);
        Assert.Equal("lumose", result.Source); Assert.Equal(128, result.Now!.Value); Assert.Equal(6, result.Now.Delta);
        Assert.True(result.Now.Stale); Assert.Equal("FortyFiveUp", result.Now.Direction); Assert.Equal(288, result.TimeInRange!.Samples);
        Assert.Equal(84, result.Pump!.Reservoir); Assert.Null(result.Pump.Battery); Assert.Equal(1.2, result.Iob); Assert.Null(result.Cob);
        Assert.Equal("looping", result.Loop); Assert.Equal("AI example.", result.Extras!.Brief);
    }

    [Fact]
    public void NoCurrentReadingDoesNotPromoteHistory()
    {
        var history = JsonNode.Parse($$$"""{"readings":[{"value":100,"reading_timestamp":"{{{Stamp(Now)}}}"}]}""");
        var result = LumoseSource.Parse(null, history, null, null, null, null, Now);
        Assert.Null(result.Now); Assert.Single(result.History); Assert.Null(result.TimeInRange);
    }

    private sealed class Fake : HttpMessageHandler
    {
        public List<(string Path, string? Key)> Seen { get; } = [];
        protected override Task<HttpResponseMessage> SendAsync(HttpRequestMessage req, CancellationToken ct)
        {
            Seen.Add((req.RequestUri!.PathAndQuery, req.Headers.GetValues("X-API-Key").Single()));
            if (req.RequestUri.AbsolutePath.EndsWith("/current")) return Task.FromResult(new HttpResponseMessage(HttpStatusCode.NotFound));
            var body = req.RequestUri.AbsolutePath.EndsWith("/briefs") ? """{"briefs":[{"ai_summary":"First sentence. Second sentence."}]}""" : "{}";
            return Task.FromResult(new HttpResponseMessage(HttpStatusCode.OK) { Content = new StringContent(body, Encoding.UTF8, "application/json") });
        }
    }
    [Fact]
    public async Task UsesHeaderAndCachesBriefWithoutExposingKey()
    {
        const string key = "ggpt_synthetic_key"; var fake = new Fake(); using var source = new LumoseSource(fake);
        var config = new GlucoseConfig { LumoseUrl = "https://lumose.example", LumoseApiKey = key };
        var first = await source.FetchAsync(config, CancellationToken.None); var second = await source.FetchAsync(config, CancellationToken.None);
        Assert.Null(first.Now); Assert.Equal("First sentence.", first.Extras!.Brief); Assert.Equal(first.Extras.Brief, second.Extras!.Brief);
        Assert.Single(fake.Seen, x => x.Path.Contains("/briefs")); Assert.All(fake.Seen, x => { Assert.Equal(key, x.Key); Assert.DoesNotContain(key, x.Path); });
        Assert.DoesNotContain(key, JsonSerializer.Serialize(first));
    }
    [Fact]
    public void LumoseKeyIsRedactedAndOnlyPreservedForSameAddress()
    {
        var json = JsonNode.Parse("""{"glucose":{"lumoseApiKey":"ggpt_synthetic_key"}}""")!.AsObject(); GlucoseMonitor.RedactSettings(json);
        Assert.Null(json["glucose"]!["lumoseApiKey"]); Assert.True(json["glucose"]!["lumoseKeySet"]!.GetValue<bool>());
        var saved = new GlucoseConfig { LumoseUrl = "https://example.org", LumoseApiKey = "ggpt_synthetic_key" };
        var cfg = new AgentConfig { Glucose = new GlucoseConfig { LumoseUrl = "https://example.org" } };
        Assert.True(GlucoseMonitor.KeepToken(cfg, saved)); Assert.Equal(saved.LumoseApiKey, cfg.Glucose.LumoseApiKey);
        cfg.Glucose = new GlucoseConfig { LumoseUrl = "https://other.example" }; Assert.False(GlucoseMonitor.KeepToken(cfg, saved));
    }
}
