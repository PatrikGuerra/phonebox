package net.oxog.phonebox.legacy;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.CheckBox;
import android.widget.CompoundButton;
import android.widget.SeekBar;
import android.os.Handler;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import static android.widget.LinearLayout.*;
import android.widget.LinearLayout.LayoutParams;
import android.view.View.OnClickListener;
import net.oxog.phonebox.legacy.LayoutPanel.HistoryChart;
import net.oxog.phonebox.legacy.LayoutPanel.VolumeBar;

/** The state every widget card shares, and a declaration for each of its methods so the classes of the chain can call one another. */
abstract class CardBase {
    LayoutPanel outer;

        JSONObject widget, options;

        String type, pageId;

        boolean insideStack;

        LinearLayout box, content;

        TextView caption, body;

        Spark spark;
 TextView statSub;

        TextView glucoseValue, glucoseDetail, glucoseExtras;
 GlucoseChart glucoseChart;

        String contentKey = "";

        HistoryChart chart;

        JSONArray chartMetrics;

        TextView chartSub;
 LinearLayout chartMain, metersList;

        LegacyHtmlWidget html;

        long timerUntil;

        int timerSeconds;

        long stopwatchStart, stopwatchElapsed;

        boolean adjusting;

        JSONArray stackItems;
 int stackIndex;
 boolean stackPaused;
 long stackLast;
 Card stackChild;
 LinearLayout stackHost;
 TextView stackDots;

        TextView clockTime, clockDate, clockWeather;

        TextView mediaPlaceholder, mediaArtist, mediaVolumeValue;
 SeekBar mediaVolume;
 Button mediaMute;
 LinearLayout mediaControls;
 int mediaMuteIcon = -1;
 boolean mediaVolumeDragging;

        android.widget.ImageView mediaImage;
 SeekBar mediaSeek;
 TextView mediaTime, mediaTotal, mediaTitle;
 Button mediaPlay;
 int mediaPlayIcon = -1;
 String mediaArt = "", mediaTrack = "", mediaPlayer = "", draggingTrack = "";
 boolean mediaDragging;
 long mediaDuration;

        // ---- timer, pomodoro, stopwatch, counter, checklist, note and label, after the original's time widgets:
        //      a dial or a big light number, round icon buttons, state kept in SharedPreferences
        Ring dial;
 TextView bigText, phaseText, countText;
 LinearLayout btnRow;
 int timerTotal, pomoStep, pomoCount;
 LinearLayout swLaps;
 String swShown = "";

        int circleCount = 2;

        // ---- weather & sky widgets, after the original's W.weather, W.forecast, W.sun, W.air and W.moon
        TextView skySub, skyTemp, skyMeta, skyValue, skyNote, skyLeft, skyMid, skyRight, skyMoonText;
 LinearLayout skyRow;
 SunArc skyArc;
 MoonDisc skyMoon, skyMoonIcon;
 String skyKey = "";

        TextView skyHeaderTitle;
 View skyMoonView;
 MonthGrid skyCalendar;

        Ring gaugeRing;
 TextView gaugeLabel, gaugeSub;

        static final String QUOTA_COLORS = "antigravity=#38bdf8,claude=#d97757,codex=#e5e7eb,cursor=#67e8f9,grok=#f8fafc";

        int quotaOffset;
 long quotaRotated;

        TextView cdValue, cdSub;

        // ---- Vikunja tasks, after the web W.vikunja: priority dot, title, then project, due date and progress; overdue in red
        long vkArmed = -1, vkArmedAt;
 final java.util.HashMap<Long, Long> vkDone = new java.util.HashMap<Long, Long>();
 // id -> when it was sent
        static final String VK_PRIORITY = "0,0xff94a3b8,0xff60a5fa,0xfff59e0b,0xfff97316,0xffef4444";

        // ---- volume, after the original's W.volume (widgets/pc.js): title, the bar with its value, then mute, − and +
        VolumeBar volBar;
 TextView volValue;
 LinearLayout volRow;
 Button volMute, volDown, volUp;
 Boolean volVertical;

        // ---- agenda and next up, after the original's W.agenda and W.nextup (widgets/pc.js)
        LinearLayout agendaList;
 TextView nuWhen, nuTitle, nuMeta;
 Bar nuBar;
 LayoutParams nuSpace;

        TextView clockStatus, clockTemp;
 boolean clockWarning;

        boolean processLinked;

        android.widget.PopupWindow procDialog;
 LinearLayout procRows;
 boolean procByCpu;

        /** In-app sheet in the panel's own style (dim backdrop, dark card, metric-colored title), not a system dialog. */
        long procAsked;

        // docker: a row per container with a state dot; a tap opens restart / stop / start when the widget allows control
        String dockerOpen = "";

        // home assistant: a grid of entity tiles with an icon, the name and the state; lit amber when on, a tap switches what may be switched
        final java.util.HashMap<String, Long> haBusy = new java.util.HashMap<String, Long>();

        // mqtt: the connection, the pushed values it lists and, with control on, its buttons, toggles and sliders (a tap arms, a second one sends)
        String mqArmed = "";
 long mqArmedAt;
 double mqPending = Double.NaN;
 boolean mqDragging;

        // ---- wave 7, after the original's W.wordclock, W.quote, W['water-intake'], W['meeting-timer'], W.breathe and W.focushistory
        final String[] PT_HOURS = { "doze", "uma", "duas", "três", "quatro", "cinco", "seis", "sete", "oito", "nove", "dez", "onze" }
;

        // quote: one quote from a local list, the same for `minutes`; a tap shows the next
        final String[][] QUOTES = { { "The best way out is always through.", "Robert Frost" }, { "Simplicity is the ultimate sophistication.", "Leonardo da Vinci" }, { "Well begun is half done.", "Aristotle" },
            { "Premature optimization is the root of all evil.", "Donald Knuth" }, { "Talk is cheap. Show me the code.", "Linus Torvalds" }, { "First, solve the problem. Then, write the code.", "John Johnson" },
            { "Programs must be written for people to read.", "Harold Abelson" }, { "Make it work, make it right, make it fast.", "Kent Beck" }, { "Deleted code is debugged code.", "Jeff Sickel" },
            { "Waste no more time arguing what a good man should be. Be one.", "Marcus Aurelius" }, { "What stands in the way becomes the way.", "Marcus Aurelius" }, { "We suffer more often in imagination than in reality.", "Seneca" },
            { "Luck is what happens when preparation meets opportunity.", "Seneca" }, { "Do what you can, with what you have, where you are.", "Theodore Roosevelt" }, { "Nothing in life is to be feared, it is only to be understood.", "Marie Curie" },
            { "Imagination is more important than knowledge.", "Albert Einstein" }, { "Knowledge is power.", "Francis Bacon" }, { "Measure twice, cut once.", "Proverb" }, { "Rome wasn\u2019t built in a day.", "Proverb" },
            { "Drop by drop, a lake is formed.", "Turkish proverb" }, { "Patience is bitter, but its fruit is sweet.", "Proverb" }, { "A journey of a thousand miles begins with a single step.", "Laozi" } }
;

        int quoteOffset;

        // meeting-timer: elapsed time with start/pause and reset, red once it passes `minutes`
        TextView meetingClock;
 String meetingKey = "";

        // chargecare: this tablet's battery with the charge guard's band from the PC's settings
        Ring careRing;
 TextView careText;

        // ---- wave 10a, after the original's W['llama-swap'], W.lyrics and W.spectrum. Lyrics lines are not tappable (no seek) and the spectrum has no album colours.
        // llama-swap: the router's loaded models, the requests in flight (their seconds keep running here between polls), today's totals and the speed
        String llsRaw = "";
 long llsAt;

        // lyrics: the words of the song on the PC, the line being sung lit and kept in the middle. The bridge asks the agent (LRCLIB) and the tablet only draws; the position runs here between the bridge's samples.
        android.widget.ScrollView lyScroll;
 LinearLayout lyList;
 TextView lyNote;
 String lyKey = "", lyTrack = "";
 final ArrayList<TextView> lyRows = new ArrayList<TextView>();
 long[] lyTimes = new long[0];
 int lyShown = -2;
 long lySample = -1, lySampleAt;

        // spectrum: LED bars of the sound the PC plays. The bridge polls the agent about 5 times a second and the bars animate the fall between frames; a frame is fed straight to the bars (see spectrumFrame in LayoutPanel)
        SpectrumBars specBars;
 TextView specMsg;

        // ---- wave 10b, after the original's W.discord, W['discord-bar'], W.steam, W['steam-activity'] and W['steam-library'].
        // Images (avatars, covers, server icons) are not sent to the tablet: a coloured circle or square with the initial stands in.
        final java.util.HashSet<String> dcOpen = new java.util.HashSet<String>();
 String slArmed = "";

        // ---- wave 11, after the original's W.image and W.photos: the bridge downloads and shrinks the picture, the tablet decodes one small JPEG. camera and dictate need APIs Android 2.3 lacks.
        android.widget.ImageView picView;
 android.graphics.Bitmap picBitmap;
 String picKey = "", picNote = "";
 TextView picText;
    abstract Button circle(LinearLayout row, String icon, boolean main, int color, OnClickListener l);
    abstract void circleIcon(Button b, String icon, boolean main);
    abstract void titleRow(String title, int color);
    abstract float cardDp();
    abstract int circleSize(int count);
    abstract LinearLayout buttonRow();
    abstract String clock(long seconds);
    abstract int accentOf(int fallback);
    abstract void scaleBig(float fraction, int min, int max);
    abstract void initTimer();
    abstract void timerButtons();
    abstract void tickTimer();
    abstract ArrayList<int[]> pomoPlan();
    abstract void initPomodoro();
    abstract void savePomodoro();
    abstract void tickPomodoro();
    abstract void initStopwatch();
    abstract void tickStopwatch();
    abstract void renderLaps();
    abstract void renderCounter(JSONObject data);
    abstract void renderChecklist(JSONObject data);
    abstract void styleNote();
    abstract void styleLabel();
    abstract String timerKey();
    abstract void dispose();
    abstract String stackChildId();
    abstract void initStack();
    abstract void showStack();
    abstract void rotateStack(int by);
    abstract TextView skyHeader(String title, int color);
    abstract void initSky(float scale);
    abstract void renderCalendar(long now);
    abstract void renderSky(JSONObject data);
    abstract void renderForecast(JSONObject wx);
    abstract java.util.Date parseDay(String date);
    abstract void renderSun(JSONObject sun, long now);
    abstract void renderAir(JSONObject air);
    abstract String duration(long ms);
    abstract void fillWeather(JSONObject wx, TextView temp, TextView meta, int iconSize, boolean boldFirstLine);
    abstract void renderWorldClock(JSONObject data);
    abstract Ring ringIn(LinearLayout parent, int color);
    abstract void renderGauge(JSONObject data);
    abstract void renderBattery();
    abstract int quotaColor(String id);
    abstract String resetText(long at);
    abstract long dayStartOf(long ms);
    abstract Object[] pace(JSONObject l);
    abstract void renderQuotas(JSONObject data);
    abstract View detailRow(String label, String value);
    abstract String tokens(double n);
    abstract void renderQuotaRing(JSONObject data);
    abstract void renderCountdown();
    abstract void renderProgress();
    abstract void renderBatteries(JSONObject data);
    abstract void renderTopProcs(JSONObject data);
    abstract void renderVikunja(JSONObject data);
    abstract String vkMeta(JSONObject t, long now);
    abstract String relDue(long due, long now);
    abstract void renderSessions(JSONObject data);
    abstract int sessionOrder(String s);
    abstract int sessionColor(String s);
    abstract String sessionText(String s);
    abstract String shortAge(long ms);
    abstract void renderGithub(JSONObject data);
    abstract void githubSection(String title, int count, JSONArray prs, int max, boolean mine, String empty);
    abstract void initVolume();
    abstract Button roundAction(LinearLayout row, String text, String op);
    abstract void volumeShown(int level, boolean muted);
    abstract void renderVolume(JSONObject data);
    abstract void initAgenda();
    abstract String hm(long ms);
    abstract long dayStart(long ms);
    abstract String dayName(long ms, long now);
    abstract String until(long ms, long now);
    abstract int eventColor(JSONObject e);
    abstract ArrayList<JSONObject> events(JSONObject data, long now, long until, boolean timedOnly);
    abstract void renderAgenda(JSONObject data);
    abstract void renderNextUp(JSONObject data, long now);
    abstract void initClock(float scale);
    abstract void fitClock();
    abstract void updateStatus();
    abstract void updateClock();
    abstract void styleMediaSeek(SeekBar seek, int height);
    abstract void initMedia();
    abstract String mediaClock(long ms);
    abstract void times(long position, long duration);
    abstract void setPlayingIcon(boolean playing);
    abstract void setMuteIcon(boolean muted);
    abstract void renderMedia(JSONObject data);
    abstract void saveTimer();
    abstract void saveStopwatch();
    abstract void initGlucose(float scale);
    abstract String glucoseNumber(double value);
    abstract void renderGlucose(JSONObject data);
    abstract void tick();
    abstract void renderStat(JSONObject data);
    abstract String dots(String... parts);
    abstract String join(String a, String b);
    abstract String shortCpu(String name);
    abstract void renderChart(JSONObject data);
    abstract void renderGpu(JSONObject data);
    abstract void renderMeters(JSONObject data);
    abstract LayoutParams meterSpace();
    abstract View meter(String name, String value, double share, int color);
    abstract void bindProcessLink();
    abstract void askProcesses();
    abstract void showProcesses(boolean byCpu);
    abstract void fillProcesses();
    abstract void refresh(JSONObject data);
    abstract String privacyValue(JSONObject privacy, String key);
    abstract void renderSystem(JSONObject data);
    abstract void renderSafety(JSONObject data);
    abstract void renderProcesses(JSONObject data);
    abstract void sortProcesses(ArrayList<JSONObject> list, boolean byCpu);
    abstract String memText(double mb);
    abstract View processRow(JSONObject p, boolean byCpu, double max, int color, boolean card);
    abstract void showProcessDetail(JSONObject p);
    abstract void renderAudio(JSONObject data);
    abstract void renderObs(JSONObject data);
    abstract void renderRadio(JSONObject data);
    abstract void renderDeck(JSONObject data);
    abstract boolean selected(JSONArray ids, String id);
    abstract void renderPageButtons();
    abstract void renderShortcuts(JSONObject data);
    abstract int levelColor(String level, int fallback);
    abstract String levelOf(String declared, Object value);
    abstract String fmtValue(Object x);
    abstract void renderInbox(JSONObject data);
    abstract void renderPush(JSONObject data);
    abstract void bigValue(Object value, String unit, int color);
    abstract Object first(JSONObject o, String... keys);
    abstract String text(Object o);
    abstract void renderOnAir(JSONObject data);
    abstract Button smallButton(String label, int color);
    abstract LinearLayout pill(int radius, int fill, int stroke);
    abstract View dot(int color, int size);
    abstract void renderDocker(JSONObject data);
    abstract String haIcon(String domain, String state, String deviceClass);
    abstract String haState(JSONObject e);
    abstract void renderHa(JSONObject data);
    abstract void mqArm(String id);
    abstract void mqSend(JSONObject a, Double value);
    abstract boolean mqOn(Object v);
    abstract void renderMqtt(JSONObject data);
    abstract String obsDur(long ms);
    abstract void renderObsWidget(JSONObject data);
    abstract String hourWord(int hour);
    abstract String minuteWord(int m);
    abstract void renderWordClock(JSONObject data);
    abstract void initBreathe();
    abstract void renderQuote(JSONObject data);
    abstract void renderWater(JSONObject data);
    abstract void renderMeetingTimer(JSONObject data);
    abstract String focusDay(long ms);
    abstract void addFocusMinutes(int minutes);
    abstract void renderFocusHistory(JSONObject data);
    abstract String num(double v);
    abstract ArrayList<String> optionLines(String name, String[] fallback);
    abstract TextView agoSub(TextView sub, long at);
    abstract void renderHackerNews(JSONObject data);
    abstract void fxRows(JSONObject entry, int count);
    abstract void renderExchange(JSONObject data);
    abstract void renderCrypto(JSONObject data);
    abstract void renderStocks(JSONObject data);
    abstract boolean feedRead(String id);
    abstract void markFeedRead(String id);
    abstract void renderFeeds(JSONObject data);
    abstract String hostName(JSONObject data);
    abstract void renderApps(JSONObject data);
    abstract void renderPcSwitch(JSONObject data);
    abstract void renderCommand(JSONObject data);
    abstract void renderRules(JSONObject data);
    abstract void renderChargeCare(JSONObject data);
    abstract String llsTok(JSONObject d, String name);
    abstract void renderLlamaSwap(JSONObject data);
    abstract void initLyrics();
    abstract void lyricsNote(String text);
    abstract int lyOffset(String app);
    abstract void renderLyrics(JSONObject data);
    abstract void followLyrics(JSONObject m);
    abstract void initSpectrum();
    abstract void feedSpectrum(JSONObject s);
    abstract void renderSpectrum(JSONObject data);
    abstract int rowsFit(int chromeDp, int rowDp);
    abstract TextView ellipsized(TextView t);
    abstract int nameColor(String name);
    abstract String firstLetter(String name);
    abstract void addAvatar(LinearLayout row, String name, int sizeDp, int ring);
    abstract String agoText(long ms);
    abstract void gone(String text);
    abstract void rerender();
    abstract boolean dcCan(JSONObject dc, String op);
    abstract View dcButton(String icon, String fallback, boolean on, boolean enabled, String op);
    abstract void renderDiscord(JSONObject data);
    abstract void renderDiscordBar(JSONObject data);
    abstract String steamLabel(JSONObject f);
    abstract void renderSteam(JSONObject data);
    abstract void renderSteamActivity(JSONObject data);
    abstract void renderSteamLibrary(JSONObject data);
    abstract void renderGuba(JSONObject data);
    abstract void renderHaDash(JSONObject data);
    abstract void showPicture(String b64, String key, boolean contain, String caption, String message, boolean fade);
    abstract void renderImage(JSONObject data);
    abstract void renderPhotos(JSONObject data);
    abstract void renderUnavailable(String what);
    abstract void editNote();
    abstract void addCommand(LinearLayout row, String text, String kind, String id, String op);
    abstract void renderAppConsole(JSONObject data);
}
