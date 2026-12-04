namespace PhoneBox.Agent;

/// <summary>Optional page-only colors. Null inherits the existing theme.</summary>
public sealed class PagePalette
{
    public string? Background { get; set; }
    public string? HeaderBackground { get; set; }
    public string? Surface { get; set; }
    public string? Border { get; set; }
    public string? Title { get; set; }
    public string? Text { get; set; }
    public string? MutedText { get; set; }
    public string? Icon { get; set; }
    public string? ButtonBackground { get; set; }
    public string? ButtonText { get; set; }
    public string? ButtonPressed { get; set; }
    public string? ButtonDisabled { get; set; }
    public string? Chart1 { get; set; }
    public string? Chart2 { get; set; }
    public string? Chart3 { get; set; }
    public string? Chart4 { get; set; }
    public string? Chart5 { get; set; }

    private static string? Color(string? value) => value is { Length: 7 } && value[0] == '#'
        && value.AsSpan(1).IndexOfAnyExcept("0123456789abcdefABCDEF") < 0 ? value.ToUpperInvariant() : null;
    internal void Normalize()
    {
        Background = Color(Background); HeaderBackground = Color(HeaderBackground); Surface = Color(Surface);
        Border = Color(Border); Title = Color(Title); Text = Color(Text); MutedText = Color(MutedText); Icon = Color(Icon);
        ButtonBackground = Color(ButtonBackground); ButtonText = Color(ButtonText); ButtonPressed = Color(ButtonPressed);
        ButtonDisabled = Color(ButtonDisabled); Chart1 = Color(Chart1); Chart2 = Color(Chart2); Chart3 = Color(Chart3); Chart4 = Color(Chart4); Chart5 = Color(Chart5);
    }
}
