using System.Text.Json;
using PhoneBox.Agent;
using Xunit;

public sealed class AppearanceTests
{
    private static void WithConfig(string json, Action<ConfigStore> check)
    {
        var path = Path.Combine(Path.GetTempPath(), "phonebox-appearance-" + Guid.NewGuid().ToString("N") + ".json");
        File.WriteAllText(path, json);
        try { check(new ConfigStore(path)); }
        finally { File.Delete(path); }
    }

    [Fact]
    public void ExistingLayoutsDoNotAcquireAppearanceOverrides() => WithConfig("{}", store =>
    {
        var config = store.Get();
        Assert.Null(config.Display.Appearance);
        Assert.All(config.Pages, p => { Assert.Null(p.Appearance); Assert.Null(p.Palette); Assert.All(p.Widgets!, w => Assert.Null(w.Appearance)); });
    });

    [Fact]
    public void PagePaletteIsValidatedAndSentToThePanel() => WithConfig("""
        {"pages":[{"id":"p","title":"P","palette":{"background":"#aBc123","icon":"url(evil)","chart1":"#223344"},"widgets":[]}]}
        """, store =>
    {
        var page = store.Get().Pages.Single();
        Assert.Equal("#ABC123", page.Palette!.Background);
        Assert.Null(page.Palette.Icon);
        Assert.Equal("#223344", page.Palette.Chart1);
        var publicJson = JsonSerializer.SerializeToElement(store.Get().ToPublic(), new JsonSerializerOptions(JsonSerializerDefaults.Web));
        Assert.Equal("#ABC123", publicJson.GetProperty("pages")[0].GetProperty("palette").GetProperty("background").GetString());
        Assert.Null(publicJson.GetProperty("pages")[0].GetProperty("palette").GetProperty("icon").GetString());
    });

    [Fact]
    public void PagePalettesSurviveSaveAndStayIndependent() => WithConfig("{}", store =>
    {
        const string input = """
            {"pages":[{"id":"a","title":"A","palette":{"background":"#123456","buttonText":"#ABCDEF","chart4":"#112233","chart5":"#445566"},"widgets":[]},
                      {"id":"b","title":"B","palette":{"background":"#654321"},"widgets":[]}]}
            """;
        Assert.Null(store.Save(input));
        var reloaded = new ConfigStore(store.Path).Get();
        Assert.Equal("#123456", reloaded.Pages.Single(p => p.Id == "a").Palette!.Background);
        Assert.Equal("#ABCDEF", reloaded.Pages.Single(p => p.Id == "a").Palette!.ButtonText);
        Assert.Equal("#112233", reloaded.Pages.Single(p => p.Id == "a").Palette!.Chart4);
        Assert.Equal("#445566", reloaded.Pages.Single(p => p.Id == "a").Palette!.Chart5);
        Assert.Equal("#654321", reloaded.Pages.Single(p => p.Id == "b").Palette!.Background);
    });

    [Fact]
    public void ImportedAppearanceValuesAreBoundedAndOnlyKnownStylesAreAccepted() => WithConfig("""
        {"display":{"appearance":{"style":"url(private)","font":"url(evil)","fontScale":999,"radius":999,"gap":-5,"padding":99,"pagePadding":99}},
         "pages":[{"id":"p","title":"P","appearance":{"style":"flat","font":"serif","fontScale":10,"border":false},"widgets":[
          {"type":"note","w":6,"h":6,"appearance":{"font":"mono","fontScale":135,"radius":-5,"gap":99,"pagePadding":99,"shadow":false}}]}]}
        """, store =>
    {
        var config = store.Get();
        var global = config.Display.Appearance!;
        Assert.Null(global.Style); Assert.Null(global.Font); Assert.Equal(200, global.FontScale);
        Assert.Equal(32, global.Radius); Assert.Equal(0, global.Gap);
        Assert.Equal(24, global.Padding); Assert.Equal(32, global.PagePadding);
        var page = config.Pages.Single(); Assert.Equal("flat", page.Appearance!.Style); Assert.Equal("serif", page.Appearance.Font); Assert.Equal(50, page.Appearance.FontScale); Assert.False(page.Appearance.Border);
        var widget = page.Widgets!.Single(); Assert.Equal("mono", widget.Appearance!.Font); Assert.Equal(135, widget.Appearance.FontScale); Assert.Equal(0, widget.Appearance.Radius);
        Assert.Null(widget.Appearance.Gap); Assert.Null(widget.Appearance.PagePadding); Assert.False(widget.Appearance.Shadow);
        var publicJson = JsonSerializer.SerializeToElement(config.ToPublic(), new JsonSerializerOptions(JsonSerializerDefaults.Web));
        Assert.Equal("flat", publicJson.GetProperty("pages")[0].GetProperty("appearance").GetProperty("style").GetString());
        Assert.Equal("mono", publicJson.GetProperty("pages")[0].GetProperty("widgets")[0].GetProperty("appearance").GetProperty("font").GetString());
        Assert.Equal(135, publicJson.GetProperty("pages")[0].GetProperty("widgets")[0].GetProperty("appearance").GetProperty("fontScale").GetInt32());
        Assert.Equal(0, publicJson.GetProperty("pages")[0].GetProperty("widgets")[0].GetProperty("appearance").GetProperty("radius").GetInt32());
    });

    [Fact]
    public void DuplicatedWidgetsHaveIndependentAppearance()
    {
        var original = new WidgetConfig { Type = "note", Appearance = new() { Style = "flat", Font = "mono", FontScale = 125, Radius = 24 } };
        var clone = original.Clone();
        clone.Appearance!.Radius = 0;
        clone.Appearance.Font = "serif";
        clone.Appearance.FontScale = 90;
        Assert.Equal(24, original.Appearance.Radius);
        Assert.Equal("mono", original.Appearance.Font);
        Assert.Equal(125, original.Appearance.FontScale);
    }

    [Fact]
    public void InvalidAppearanceTypesDoNotOverwriteSettings() => WithConfig("{}", store =>
    {
        Assert.StartsWith("Invalid JSON:", store.Save("""{"display":{"appearance":{"radius":"invalid"}}}"""));
        Assert.StartsWith("Invalid JSON:", store.Save("""{"display":{"appearance":{"fontScale":"huge"}}}"""));
        Assert.StartsWith("Invalid JSON:", store.Save("""{"pages":[{"id":"p","palette":{"background":123}}]}"""));
        Assert.Equal("{}", File.ReadAllText(store.Path));
    });
}
