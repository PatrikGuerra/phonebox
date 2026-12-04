using PhoneBox.Agent;
using Xunit;

public class LucideResourcesTests
{
    [Theory]
    [InlineData("www/lucide.ttf")]
    [InlineData("www/lucide.js")]
    [InlineData("www/lucide.css")]
    public void WebAssetsAreEmbeddedInTheAgent(string path)
    {
        using var stream = AppPaths.Resource(path);
        Assert.NotNull(stream);
        Assert.True(stream.Length > 0);
    }
}
