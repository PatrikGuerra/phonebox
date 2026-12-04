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

abstract class CardQuota extends CardSky {

        int quotaColor(String id) { String base = id == null ? "" : id.split("@")[0]; for (String pair : QUOTA_COLORS.split(",")) if (pair.startsWith(base + "=")) return android.graphics.Color.parseColor(pair.substring(pair.indexOf('=') + 1)); return 0xff94a3b8; }

        String resetText(long at) {
            if (at <= 0) return ""; long now = outer.nowMillis(); java.text.SimpleDateFormat hm = new java.text.SimpleDateFormat("HH:mm", java.util.Locale.getDefault()); hm.setTimeZone(outer.hostZone());
            java.text.SimpleDateFormat day = new java.text.SimpleDateFormat("EEE HH:mm", java.util.Locale.getDefault()); day.setTimeZone(outer.hostZone());
            return (dayStartOf(at) == dayStartOf(now) ? hm : day).format(new java.util.Date(at)) + " · em " + duration(Math.max(0, at - now));
        }

        long dayStartOf(long ms) { java.util.Calendar c = java.util.Calendar.getInstance(outer.hostZone()); c.setTimeInMillis(ms); c.set(java.util.Calendar.HOUR_OF_DAY, 0); c.set(java.util.Calendar.MINUTE, 0); c.set(java.util.Calendar.SECOND, 0); c.set(java.util.Calendar.MILLISECOND, 0); return c.getTimeInMillis(); }

        /** The original's paceInfo(): share of the window gone, and a short verdict; null without a window. */
        Object[] pace(JSONObject l) {
            long resets = l.optLong("resetsAt", 0); double win = l.optDouble("windowSec", 0) * 1000, percent = l.optDouble("percent", 0); if (resets <= 0 || win <= 0) return null;
            double left = resets - outer.nowMillis(), elapsed = Math.min(1, Math.max(0, 1 - left / win));
            if (percent >= 100) return new Object[] { elapsed, "over", "limite atingido" };
            if (elapsed < .04 || percent < 1) return new Object[] { elapsed, "calm", "sobra bastante" };
            double rate = percent / (elapsed * win), to100 = (100 - percent) / rate; if (to100 < left) return new Object[] { elapsed, "over", "acaba em " + duration((long)to100) };
            double diff = percent - elapsed * 100; return new Object[] { elapsed, diff > 10 ? "fast" : diff < -10 ? "calm" : "", diff > 10 ? "acima do ritmo" : diff < -10 ? "sobra bastante" : "no ritmo" };
        }

        void renderQuotas(JSONObject data) {
            JSONObject q = data.optJSONObject("quotas"); JSONArray all = q == null ? null : q.optJSONArray("providers"); ArrayList<JSONObject> list = new ArrayList<JSONObject>();
            String wanted = "," + options.optString("providers", "").replace(" ", "") + ",";
            JSONObject display = outer.payload == null ? null : outer.payload.optJSONObject("layout"); display = display == null ? null : display.optJSONObject("codexBar");
            JSONArray w = options.optJSONArray("providers"); if (w == null && display != null) w = display.optJSONArray("providers"); // like the original: no list means the shared one
            if (w != null) { StringBuilder b = new StringBuilder(","); for (int i = 0; i < w.length(); i++) b.append(w.optString(i)).append(","); wanted = b.toString(); }
            if (all != null) for (int i = 0; i < all.length(); i++) { JSONObject p = all.optJSONObject(i); if (p != null && (wanted.length() <= 2 || wanted.contains("," + p.optString("id") + ","))) list.add(p); }
            JSONObject overview = q == null ? null : q.optJSONObject("overview");
            if (overview != null && options.optBoolean("showOverview")) try { JSONObject first = new JSONObject(); first.put("isOverview", true); first.put("overview", overview); list.add(0, first); } catch (org.json.JSONException ignored) { }
            boolean rotate = options.has("rotate") ? options.optBoolean("rotate") : display == null || display.optBoolean("rotate", true);
            int pageSize = options.has("pageSize") ? Math.max(0, Math.min(6, options.optInt("pageSize", 2))) : display == null ? 2 : display.optInt("pageSize", 2);
            int interval = options.has("rotateInterval") ? Math.max(2, Math.min(300, options.optInt("rotateInterval", 8))) : display == null ? 8 : display.optInt("rotateInterval", 8);
            boolean paging = rotate && pageSize > 0 && list.size() > pageSize; long now = android.os.SystemClock.elapsedRealtime();
            if (paging && now - quotaRotated >= interval * 1000L) { if (quotaRotated > 0) quotaOffset = (quotaOffset + 1) % list.size(); quotaRotated = now; }
            if (quotaOffset >= Math.max(1, list.size())) quotaOffset = 0;
            ArrayList<JSONObject> visible = new ArrayList<JSONObject>(); if (paging) for (int i = 0; i < pageSize; i++) visible.add(list.get((quotaOffset + i) % list.size())); else visible.addAll(list);
            String key = visible.toString() + quotaOffset + (outer.nowMillis() / 30000) + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            if (caption.getContentDescription() == null) caption.setVisibility(GONE);
            if (q == null) { content.addView(outer.pageText("As cotas chegam quando o PC estiver conectado.", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { content.addView(outer.pageText(wanted.length() > 2 ? "Sem dados para os provedores escolhidos" : "Nenhum provedor de cota ativo", 13, 0xff91a8be, false)); return; }
            LinearLayout grid = new LinearLayout(outer.activity); content.addView(grid, new LayoutParams(-1, 0, 1));
            for (JSONObject p : visible) {
                if (p.optBoolean("isOverview")) { overviewCard(grid, p.optJSONObject("overview"), paging); continue; }                int color = quotaColor(p.optString("id")); JSONArray limits = p.optJSONArray("limits"); int n = limits == null ? 0 : limits.length();
                LinearLayout card = new LinearLayout(outer.activity); card.setOrientation(VERTICAL); card.setPadding(outer.activity.dp(n >= 4 ? 10 : 14), outer.activity.dp(n >= 4 ? 8 : 10), outer.activity.dp(n >= 4 ? 10 : 14), outer.activity.dp(n >= 4 ? 8 : 10));
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { color & 0x00ffffff | 0x21000000, outer.colors.get("surface", 0xff111316) }); bg.setCornerRadius(outer.activity.dp(18)); bg.setStroke(outer.activity.dp(1), outer.colors.get("border", 0x14ffffff)); outer.activity.background(card, bg);
                LayoutParams cs = new LayoutParams(0, -1, paging ? 1 : Math.max(1, n) + .3f); if (grid.getChildCount() > 0) cs.leftMargin = outer.activity.dp(10); grid.addView(card, cs);
                LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); card.addView(head, new LayoutParams(-1, -2));
                head.addView(outer.activity.text("●", 15, color, true)); TextView nm = outer.pageText(p.optString("name"), 15, 0xffedf5ff, true); nm.setPadding(outer.activity.dp(8), 0, outer.activity.dp(8), 0); head.addView(nm);
                if (p.optString("plan", "").length() > 0 && !p.isNull("plan")) { TextView plan = outer.activity.text(p.optString("plan"), 11, color, true); plan.setPadding(outer.activity.dp(8), outer.activity.dp(2), outer.activity.dp(8), outer.activity.dp(2)); outer.activity.background(plan, outer.activity.shape(color & 0x00ffffff | 0x26000000, 0)); head.addView(plan); }
                TextView upd = outer.pageText(p.isNull("updatedAt") ? "" : "há " + duration(Math.max(0, System.currentTimeMillis() - p.optLong("updatedAt"))), 11, 0xff5b6472, false); upd.setGravity(Gravity.RIGHT); head.addView(upd, new LayoutParams(0, -2, 1));
                LinearLayout rings = new LinearLayout(outer.activity); rings.setGravity(Gravity.CENTER); if (n >= 4) compactRings(card, p, limits, color); else card.addView(rings, new LayoutParams(-1, 0, 1));
                for (int i = 0; i < n && n < 4; i++) { JSONObject l = limits.optJSONObject(i); if (l == null) continue; Object[] pc = pace(l); double percent = l.optDouble("percent", 0);
                    int rc = percent >= 95 || "critical".equals(l.optString("severity")) ? 0xffef4444 : percent >= 80 || "warning".equals(l.optString("severity")) ? 0xfff59e0b : color;
                    LinearLayout col = new LinearLayout(outer.activity); col.setOrientation(VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL); rings.addView(col, new LayoutParams(0, -1, 1));
                    Ring ring = ringIn(col, rc); ring.set((float)percent, rc, String.valueOf(Math.round(percent)), "%", pc == null ? -1 : ((Double)pc[0]).floatValue());
                    TextView lab = outer.pageText(l.optString("label"), 12, 0xffedf5ff, true); lab.setGravity(Gravity.CENTER); lab.setSingleLine(true); col.addView(lab, new LayoutParams(-1, -2));
                    if (p.optString("id").equals("codex")) { TextView left = outer.activity.text(Math.max(0, Math.round(100 - percent)) + "% restante", 11, 0xff86efac, true); left.setGravity(Gravity.CENTER); col.addView(left, new LayoutParams(-1, -2)); }
                    String reset = l.optLong("resetsAt", 0) > 0 ? resetText(l.optLong("resetsAt")) : l.optString("resetDescription", ""); TextView rs = outer.pageText(reset, 11, 0xff91a8be, false); rs.setGravity(Gravity.CENTER); rs.setSingleLine(true); rs.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(rs, new LayoutParams(-1, -2));
                    if (pc != null) { String cls = (String)pc[1]; TextView pt = outer.activity.text((String)pc[2], 11, cls.equals("over") ? 0xfffca5a5 : cls.equals("fast") ? 0xfffbbf24 : 0xff86efac, true); pt.setGravity(Gravity.CENTER); col.addView(pt, new LayoutParams(-1, -2)); } }
                if (n == 0) rings.addView(outer.pageText("Sem dados", 12, 0xff91a8be, false));
                JSONObject cx = p.optJSONObject("codex");
                if (cx != null) { LinearLayout details = new LinearLayout(outer.activity); details.setOrientation(VERTICAL); card.addView(details, new LayoutParams(-1, -2));
                    if (cx.optString("model", "").length() > 0 && !cx.isNull("model")) details.addView(detailRow("Última sessão local", cx.optString("model") + (cx.isNull("effort") ? "" : " · " + cx.optString("effort"))));
                    if (!cx.isNull("totalTokens")) details.addView(detailRow("Tokens da sessão", tokens(cx.optDouble("totalTokens"))));
                    if (!cx.isNull("lastInput") && cx.optDouble("contextWindow", 0) > 0) details.addView(detailRow("Contexto", tokens(cx.optDouble("lastInput")) + " / " + tokens(cx.optDouble("contextWindow")))); }
                String extra = p.isNull("extra") ? "" : p.optString("extra"), err = p.isNull("error") ? "" : p.optString("error");
                if (extra.length() > 0 || err.length() > 0) { LinearLayout foot = new LinearLayout(outer.activity); LayoutParams fs = new LayoutParams(-1, -2); fs.topMargin = outer.activity.dp(6); card.addView(foot, fs);
                    TextView ex = outer.activity.text(extra, 11, extra.startsWith("Limit reached") ? 0xfffca5a5 : 0xff8a94a3, false); ex.setSingleLine(true); ex.setEllipsize(android.text.TextUtils.TruncateAt.END); foot.addView(ex, new LayoutParams(0, -2, 1));
                    if (err.length() > 0) { TextView er = outer.activity.text(err, 11, 0xfffca5a5, false); er.setSingleLine(true); er.setEllipsize(android.text.TextUtils.TruncateAt.END); foot.addView(er, new LayoutParams(0, -2, 1)); } }
            }
            if (paging) { LinearLayout dots = new LinearLayout(outer.activity); dots.setGravity(Gravity.CENTER); LayoutParams ds = new LayoutParams(-1, outer.activity.dp(14)); ds.topMargin = outer.activity.dp(4); content.addView(dots, ds);
                for (int i = 0; i < list.size(); i++) { final int at = i; View dot = new View(outer.activity); android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor(i == quotaOffset ? 0xb3ffffff : 0x38ffffff); outer.activity.background(dot, c);
                    LayoutParams s = new LayoutParams(outer.activity.dp(7), outer.activity.dp(7)); s.leftMargin = s.rightMargin = outer.activity.dp(4); dots.addView(dot, s); }
                content.setClickable(true); final int size = list.size(); content.setOnClickListener(new OnClickListener() { public void onClick(View v) { quotaOffset = (quotaOffset + 1) % size; quotaRotated = android.os.SystemClock.elapsedRealtime(); contentKey = ""; refresh(outer.payload); } }); }
        }

        // four or more limits: two columns of small rings, one-line labels, no pace line (q-rings-grid in the original)
        void compactRings(LinearLayout card, JSONObject p, JSONArray limits, int color) {
            LinearLayout grid = new LinearLayout(outer.activity); grid.setOrientation(VERTICAL); grid.setGravity(Gravity.CENTER); card.addView(grid, new LayoutParams(-1, 0, 1));
            float d = outer.activity.getResources().getDisplayMetrics().density; int ring = (int)Math.max(outer.activity.dp(40), Math.min(outer.activity.dp(86), (box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) * .34f));
            LinearLayout row = null;
            for (int i = 0; i < limits.length(); i++) { JSONObject l = limits.optJSONObject(i); if (l == null) continue; double percent = l.optDouble("percent", 0);
                int rc = percent >= 95 || "critical".equals(l.optString("severity")) ? 0xffef4444 : percent >= 80 || "warning".equals(l.optString("severity")) ? 0xfff59e0b : color; Object[] pc = pace(l);
                if (row == null || row.getChildCount() == 2) { row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER); LayoutParams rs = new LayoutParams(-1, -2); if (grid.getChildCount() > 0) rs.topMargin = outer.activity.dp(6); grid.addView(row, rs); }
                LinearLayout col = new LinearLayout(outer.activity); col.setOrientation(VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL); LayoutParams cs = new LayoutParams(0, -2, 1); if (row.getChildCount() > 0) cs.leftMargin = outer.activity.dp(14); row.addView(col, cs);
                Ring r = new Ring(outer.activity, rc); col.addView(r, new LayoutParams(ring, ring)); r.set((float)percent, rc, String.valueOf(Math.round(percent)), "%", pc == null ? -1 : ((Double)pc[0]).floatValue());
                TextView lab = outer.pageText(l.optString("label"), 11, 0xffedf5ff, true); lab.setGravity(Gravity.CENTER); lab.setSingleLine(true); lab.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(lab, new LayoutParams(-1, -2));
                if (p.optString("id").equals("codex")) { TextView left = outer.activity.text(Math.max(0, Math.round(100 - percent)) + "% restante", 10, 0xff86efac, true); left.setGravity(Gravity.CENTER); col.addView(left, new LayoutParams(-1, -2)); }
                String reset = l.optLong("resetsAt", 0) > 0 ? resetText(l.optLong("resetsAt")) : l.optString("resetDescription", ""); TextView rs = outer.pageText(reset, 10, 0xff5b6472, false); rs.setGravity(Gravity.CENTER); rs.setSingleLine(true); rs.setEllipsize(android.text.TextUtils.TruncateAt.END); col.addView(rs, new LayoutParams(-1, -2)); }
        }

        String money(double amount, String code) { try { java.text.NumberFormat f = java.text.NumberFormat.getCurrencyInstance(new java.util.Locale("pt", "BR")); f.setCurrency(java.util.Currency.getInstance(code)); return f.format(amount); } catch (IllegalArgumentException e) { return code + " " + String.format(java.util.Locale.US, "%.2f", amount); } }

        // the cost overview card (showOverview): spend and tokens over the window, the biggest subscriptions and models
        void overviewCard(LinearLayout grid, JSONObject ov, boolean paging) {
            if (ov == null) return; int color = 0xfff97316; String code = ov.optString("currencyCode", "USD");
            LinearLayout card = new LinearLayout(outer.activity); card.setOrientation(VERTICAL); card.setPadding(outer.activity.dp(14), outer.activity.dp(10), outer.activity.dp(14), outer.activity.dp(10));
            android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM, new int[] { color & 0x00ffffff | 0x21000000, outer.colors.get("surface", 0xff111316) }); bg.setCornerRadius(outer.activity.dp(18)); bg.setStroke(outer.activity.dp(1), outer.colors.get("border", 0x14ffffff)); outer.activity.background(card, bg);
            LayoutParams cs = new LayoutParams(0, -1, paging ? 1 : 1.5f); if (grid.getChildCount() > 0) cs.leftMargin = outer.activity.dp(10); grid.addView(card, cs);
            LinearLayout head = new LinearLayout(outer.activity); head.setGravity(Gravity.CENTER_VERTICAL); card.addView(head, new LayoutParams(-1, -2));
            head.addView(outer.activity.text("●", 15, color, true)); TextView nm = outer.pageText("Visão geral", 15, 0xffedf5ff, true); nm.setPadding(outer.activity.dp(8), 0, outer.activity.dp(8), 0); head.addView(nm);
            TextView plan = outer.activity.text("gasto de " + ov.optInt("windowDays", 30) + " dias", 11, color, true); plan.setPadding(outer.activity.dp(8), outer.activity.dp(2), outer.activity.dp(8), outer.activity.dp(2)); outer.activity.background(plan, outer.activity.shape(color & 0x00ffffff | 0x26000000, 0)); head.addView(plan);
            long at = ov.optLong("updatedAt", 0); TextView upd = outer.pageText(at > 0 ? "há " + duration(Math.max(0, System.currentTimeMillis() - at)) : "", 11, 0xff5b6472, false); upd.setGravity(Gravity.RIGHT); head.addView(upd, new LayoutParams(0, -2, 1));
            LinearLayout hero = new LinearLayout(outer.activity); hero.setGravity(Gravity.CENTER_VERTICAL); card.addView(hero, new LayoutParams(-1, 0, 1));
            String[][] stats = { { "Gasto estimado", money(ov.optDouble("totalCost", 0), code) }, { "Tokens registrados", tokens(ov.optDouble("totalTokens", 0)) } };
            for (int i = 0; i < 2; i++) { LinearLayout col = new LinearLayout(outer.activity); col.setOrientation(VERTICAL); col.setGravity(Gravity.CENTER_HORIZONTAL); hero.addView(col, new LayoutParams(0, -2, 1));
                TextView lab = outer.pageText(stats[i][0], 11, 0xff91a8be, false); lab.setGravity(Gravity.CENTER); col.addView(lab, new LayoutParams(-1, -2));
                TextView val = outer.pageText(stats[i][1], 22, 0xffedf5ff, true); val.setGravity(Gravity.CENTER); val.setSingleLine(true); col.addView(val, new LayoutParams(-1, -2)); }
            LinearLayout details = new LinearLayout(outer.activity); details.setOrientation(VERTICAL); card.addView(details, new LayoutParams(-1, -2));
            JSONArray subs = ov.optJSONArray("subscriptions"), models = ov.optJSONArray("topModels");
            for (int i = 0; subs != null && i < Math.min(3, subs.length()); i++) { JSONObject s = subs.optJSONObject(i); if (s != null) details.addView(detailRow(s.optString("name"), tokens(s.optDouble("tokens", 0)) + " · " + money(s.optDouble("cost", 0), s.optString("currencyCode", code)))); }
            for (int i = 0; models != null && i < Math.min(2, models.length()); i++) { JSONObject m = models.optJSONObject(i); if (m != null) details.addView(detailRow(m.optString("name"), money(m.optDouble("cost", 0), m.optString("currencyCode", code)))); }
            int count = ov.optInt("providerCount", subs == null ? 0 : subs.length()); TextView foot = outer.activity.text(count + (count == 1 ? " provedor" : " provedores"), 11, 0xff8a94a3, false); LayoutParams fs = new LayoutParams(-1, -2); fs.topMargin = outer.activity.dp(6); card.addView(foot, fs);
        }

        View detailRow(String label, String value) { LinearLayout row = new LinearLayout(outer.activity); TextView l = outer.pageText(label, 11, 0xff91a8be, false); row.addView(l, new LayoutParams(0, -2, 1)); TextView v = outer.pageText(value, 11, 0xffedf5ff, true); v.setSingleLine(true); row.addView(v); return row; }

        String tokens(double n) { return n >= 1e6 ? String.format(java.util.Locale.US, "%.1fM", n / 1e6) : n >= 1e3 ? String.format(java.util.Locale.US, "%.1fk", n / 1e3) : String.valueOf(Math.round(n)); }

        void renderQuotaRing(JSONObject data) {
            String prov = options.optString("provider", "claude"); int idx = options.optInt("limit", 0); int base = quotaColor(prov);
            JSONObject q = data.optJSONObject("quotas"); JSONArray all = q == null ? null : q.optJSONArray("providers"); JSONObject p = null;
            if (all != null) for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null && prov.equals(all.optJSONObject(i).optString("id"))) p = all.optJSONObject(i);
            JSONObject l = p == null || p.optJSONArray("limits") == null ? null : p.optJSONArray("limits").optJSONObject(idx);
            if (gaugeRing == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE);
                gaugeRing = ringIn(content, base); gaugeLabel = outer.pageText("", 11, 0xffedf5ff, true); gaugeLabel.setGravity(Gravity.CENTER); gaugeLabel.setSingleLine(true); content.addView(gaugeLabel, new LayoutParams(-1, -2));
                gaugeSub = outer.pageText("", 11, 0xff91a8be, false); gaugeSub.setGravity(Gravity.CENTER); gaugeSub.setSingleLine(true); content.addView(gaugeSub, new LayoutParams(-1, -2)); }
            String name = p == null ? prov : p.optString("name", prov);
            if (l == null) { gaugeRing.set(0, base, "—", "", -1); gaugeLabel.setText("● " + name); gaugeSub.setText(q == null ? "Aguardando..." : "Sem dados"); return; }
            Object[] pc = pace(l); double percent = l.optDouble("percent", 0); int color = percent >= 95 ? 0xffef4444 : percent >= 80 ? 0xfff59e0b : base;
            gaugeRing.set((float)percent, color, String.valueOf(Math.round(percent)), "%", pc == null ? -1 : ((Double)pc[0]).floatValue());
            gaugeLabel.setText("● " + name + " · " + l.optString("label")); gaugeSub.setText(l.optLong("resetsAt", 0) > 0 ? resetText(l.optLong("resetsAt")) : l.optString("resetDescription", ""));
            gaugeSub.setTextColor(pc != null && "over".equals(pc[1]) ? 0xfffca5a5 : outer.colors.get("mutedText", 0xff8a94a3));
        }

        // ---- countdown and time progress
        void renderCountdown() {
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^(\\d{4})-(\\d{2})-(\\d{2})(?:[ T](\\d{1,2}):(\\d{2})(?::(\\d{2}))?)?$").matcher(options.optString("target", "").trim());
            long target = -1;
            if (m.matches()) { java.util.Calendar c = java.util.Calendar.getInstance(outer.hostZone()); c.setLenient(false); try { c.clear(); c.set(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)) - 1, Integer.parseInt(m.group(3)), m.group(4) == null ? 0 : Integer.parseInt(m.group(4)), m.group(5) == null ? 0 : Integer.parseInt(m.group(5)), m.group(6) == null ? 0 : Integer.parseInt(m.group(6))); target = c.getTimeInMillis(); } catch (IllegalArgumentException e) { target = -1; } }
            if (cdValue == null) { content.removeAllViews(); if (caption.getContentDescription() == null) caption.setVisibility(GONE); content.setGravity(Gravity.CENTER);
                TextView label = outer.pageText(options.optString("label", "").length() > 0 ? options.optString("label") : "Contagem regressiva", 12, 0xff91a8be, true); label.setGravity(Gravity.CENTER); content.addView(label, new LayoutParams(-1, -2));
                cdValue = outer.pageText("—", 40, 0xffedf5ff, false); cdValue.setTypeface(outer.activity.light()); cdValue.setGravity(Gravity.CENTER); cdValue.setSingleLine(true); content.addView(cdValue, new LayoutParams(-1, -2));
                cdSub = outer.pageText("", 12, 0xff91a8be, false); cdSub.setGravity(Gravity.CENTER); content.addView(cdSub, new LayoutParams(-1, -2));
                if (target < 0) cdSub.setText("Use o formato AAAA-MM-DD ou AAAA-MM-DD HH:MM"); else { java.text.SimpleDateFormat f = new java.text.SimpleDateFormat("EEE, d MMM yyyy, HH:mm", java.util.Locale.getDefault()); f.setTimeZone(outer.hostZone()); cdSub.setText(f.format(new java.util.Date(target))); } }
            if (target < 0) return;
            long d = target - outer.nowMillis(); boolean past = d < 0; d = Math.abs(d); long days = d / 86400000, hrs = d % 86400000 / 3600000, mins = d % 3600000 / 60000, secs = d % 60000 / 1000;
            cdValue.setText((past ? "+" : "") + (days > 0 ? days + "d " + hrs + "h" : hrs > 0 ? String.format(java.util.Locale.US, "%dh %02dm", hrs, mins) : String.format(java.util.Locale.US, "%d:%02d", mins, secs)));
            cdValue.setTextColor(past ? outer.colors.get("mutedText", 0xff8a94a3) : outer.colors.get("text", 0xffeef2f6));
            float dens = outer.activity.getResources().getDisplayMetrics().density, hgt = box.getHeight() / dens, wid = (box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) / dens;
            cdValue.setTextSize(Math.max(16, Math.min(Math.min(56, hgt * .32f), wid / (cdValue.getText().length() * .5f + .5f)))); // fit the width too, like the original's cqw sizing
        }

        void renderProgress() {
            JSONObject layout = outer.payload == null ? null : outer.payload.optJSONObject("layout"), display = layout == null ? null : layout.optJSONObject("display"); String start = display == null ? "" : display.optString("weekStart", "");
            int first = start.equals("sunday") ? java.util.Calendar.SUNDAY : start.equals("auto") ? java.util.Calendar.getInstance(java.util.Locale.getDefault()).getFirstDayOfWeek() : java.util.Calendar.MONDAY;
            long now = outer.nowMillis(); String key = (now / 60000) + ":" + outer.hostZone().getRawOffset() + ":" + first; if (key.equals(contentKey)) return; contentKey = key;
            java.util.Calendar c = java.util.Calendar.getInstance(outer.hostZone()); c.setTimeInMillis(now); long day0 = dayStartOf(now);
            java.util.Calendar w = java.util.Calendar.getInstance(outer.hostZone()); w.setTimeInMillis(day0); w.add(java.util.Calendar.DAY_OF_MONTH, -((w.get(java.util.Calendar.DAY_OF_WEEK) - first + 7) % 7)); long wk0 = w.getTimeInMillis(); w.add(java.util.Calendar.DAY_OF_MONTH, 7); long wk1 = w.getTimeInMillis();
            java.util.Calendar m0 = (java.util.Calendar)c.clone(); m0.setTimeInMillis(day0); m0.set(java.util.Calendar.DAY_OF_MONTH, 1); java.util.Calendar m1 = (java.util.Calendar)m0.clone(); m1.add(java.util.Calendar.MONTH, 1);
            java.util.Calendar y0 = (java.util.Calendar)m0.clone(); y0.set(java.util.Calendar.MONTH, 0); java.util.Calendar y1 = (java.util.Calendar)y0.clone(); y1.add(java.util.Calendar.YEAR, 1);
            java.util.Calendar d1 = java.util.Calendar.getInstance(outer.hostZone()); d1.setTimeInMillis(day0); d1.add(java.util.Calendar.DAY_OF_MONTH, 1);
            double[] vals = { (now - day0) / (double)(d1.getTimeInMillis() - day0), (now - wk0) / (double)(wk1 - wk0), (now - m0.getTimeInMillis()) / (double)(m1.getTimeInMillis() - m0.getTimeInMillis()), (now - y0.getTimeInMillis()) / (double)(y1.getTimeInMillis() - y0.getTimeInMillis()) };
            content.removeAllViews(); skyHeader("Tempo", 0xff8a94a3); LinearLayout list = new LinearLayout(outer.activity); list.setOrientation(VERTICAL); LayoutParams ls = new LayoutParams(-1, 0, 1); ls.topMargin = outer.activity.dp(4); content.addView(list, ls);
            String[] names = { "Dia", "Semana", "Mês", "Ano" };
            for (int i = 0; i < 4; i++) list.addView(meter(names[i], String.format(java.util.Locale.US, i == 3 ? "%.1f%%" : "%.0f%%", vals[i] * 100), vals[i], outer.colors.get("icon", outer.accent)), meterSpace());
        }

        // ---- batteries of the PC's wireless devices, plus this tablet, like the original's W.batteries
        void renderBatteries(JSONObject data) {
            JSONArray devices = data.optJSONArray("batteries"); ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (devices != null) for (int i = 0; i < devices.length(); i++) if (devices.optJSONObject(i) != null) list.add(devices.optJSONObject(i));
            if (options.optBoolean("phone", true)) { android.content.Intent b = outer.activity.registerReceiver(null, new android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED));
                if (b != null) try { JSONObject me = new JSONObject(); me.put("name", "Este tablet"); me.put("level", b.getIntExtra(android.os.BatteryManager.EXTRA_LEVEL, -1) * 100 / Math.max(1, b.getIntExtra(android.os.BatteryManager.EXTRA_SCALE, 100))); me.put("kind", "phone"); me.put("charging", b.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, 0) != 0); if (me.optInt("level") >= 0) list.add(me); } catch (org.json.JSONException ignored) { } }
            String key = list.toString() + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            skyHeader(options.optString("title", "").length() > 0 ? options.optString("title") : "Baterias", 0xff4ade80);
            if (list.isEmpty()) { content.addView(outer.pageText(devices == null ? "Carregando..." : "Nenhum dispositivo sem fio informa bateria", 13, 0xff91a8be, false)); return; }
            int low = options.optInt("low", 20); if (low <= 0) low = 20; int barWidth = Math.max(outer.activity.dp(40), (int)((box.getWidth() - box.getPaddingLeft() - box.getPaddingRight()) * .3f)); // grid column minmax(40px, 30%)
            for (JSONObject dv : list) {
                int level = dv.optInt("level"); int color = level <= low ? 0xffef4444 : level <= low * 2 ? 0xfff59e0b : 0xff22c55e; String kind = dv.optString("kind");
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); content.addView(row, new LayoutParams(-1, 0, 1)); // rows spread like space-evenly
                String icon = kind.equals("phone") ? "lucide:smartphone" : kind.equals("mouse") ? "lucide:mouse" : kind.equals("keyboard") ? "lucide:keyboard" : kind.equals("headset") || kind.equals("headphones") ? "lucide:headphones" : kind.equals("controller") || kind.equals("gamepad") ? "lucide:gamepad-2" : "lucide:battery";
                android.graphics.drawable.Drawable glyph = outer.activity.lucide(icon, outer.activity.dp(18), outer.colors.get("mutedText", 0xff8a94a3)); android.widget.ImageView iv = new android.widget.ImageView(outer.activity); if (glyph != null) iv.setImageDrawable(glyph); LayoutParams is = new LayoutParams(outer.activity.dp(24), outer.activity.dp(20)); is.rightMargin = outer.activity.dp(8); row.addView(iv, is);
                TextView name = outer.pageText(dv.optString("name"), 14, level <= low ? 0xfffca5a5 : 0xffedf5ff, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(name, new LayoutParams(0, -2, 1));
                LayoutParams bs = new LayoutParams(barWidth, outer.activity.dp(6)); bs.leftMargin = outer.activity.dp(8); bs.rightMargin = outer.activity.dp(8); row.addView(new Bar(outer.activity, Math.max(0, Math.min(1, level / 100f)), color), bs);
                TextView pct = outer.pageText(level + "%", 14, 0xffedf5ff, true); pct.setGravity(Gravity.RIGHT); row.addView(pct, new LayoutParams(outer.activity.dp(46), -2));
                if (dv.optBoolean("charging")) { android.graphics.drawable.Drawable zap = outer.activity.lucide("lucide:zap", outer.activity.dp(13), 0xff22c55e); if (zap != null) { android.text.SpannableString s = new android.text.SpannableString("\ufffc" + level + "%"); s.setSpan(new CenteredIconSpan(zap), 0, 1, 0); pct.setText(s); } }
            }
        }

        // ---- top processes, after the original's W.topprocs: a short list, one line each, sorted by CPU or memory
        void renderTopProcs(JSONObject data) {
            final boolean byMem = "mem".equals(options.optString("sort")); JSONArray groups = data.optJSONArray("processes"); JSONObject pc = data.optJSONObject("pc");
            float d = outer.activity.getResources().getDisplayMetrics().density; int n = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 26);
            String key = (groups == null ? "" : groups.toString()) + n + outer.procIcons.size() + (pc == null ? "" : pc.optString("cpu") + pc.optString("ramUsedGb")); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            String title = byMem ? "Mais memória" : "Mais CPU"; if (pc != null) title += byMem && pc.optDouble("ramTotalGb", 0) > 0 ? " (" + Math.round(pc.optDouble("ramUsedGb") * 100 / pc.optDouble("ramTotalGb")) + "% · " + Math.round(pc.optDouble("ramUsedGb")) + "/" + Math.round(pc.optDouble("ramTotalGb")) + " GB)" : !byMem && !pc.isNull("cpu") ? " (" + Math.round(pc.optDouble("cpu")) + "%)" : "";
            skyHeader(title, outer.colors.get("title", 0xfff472b6));
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (groups != null) for (int i = 0; i < groups.length(); i++) if (groups.optJSONObject(i) != null) list.add(groups.optJSONObject(i));
            if (list.isEmpty()) { content.addView(outer.pageText("Medindo...", 13, 0xff91a8be, false)); return; }
            sortProcesses(list, !byMem);
            for (int i = 0; i < Math.min(n, list.size()); i++) { final JSONObject p = list.get(i);
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(24)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                android.graphics.Bitmap bitmap = outer.procIcon(p.optString("name")); android.widget.ImageView icon = new android.widget.ImageView(outer.activity); if (bitmap != null) icon.setImageBitmap(bitmap); LayoutParams is = new LayoutParams(outer.activity.dp(18), outer.activity.dp(18)); is.rightMargin = outer.activity.dp(8); row.addView(icon, is);
                TextView nm = outer.pageText(p.optString("title", p.optString("name")) + (p.optInt("count", 1) > 1 ? " ×" + p.optInt("count") : ""), 13, 0xffedf5ff, false); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); row.addView(nm, new LayoutParams(0, -2, 1));
                row.addView(outer.pageText(byMem ? memText(p.optDouble("memMb", 0)) : String.format(java.util.Locale.US, "%.1f%%", p.optDouble("cpu", 0)), 13, 0xffedf5ff, true));
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) { showProcessDetail(p); } }); }
        }

        void renderVikunja(JSONObject data) {
            JSONObject vk = data.optJSONObject("vikunja"); JSONArray all = vk == null ? null : vk.optJSONArray("tasks"); long now = outer.nowMillis();
            if (vkArmed >= 0 && android.os.SystemClock.elapsedRealtime() - vkArmedAt > 4000) vkArmed = -1; // like the web: a second tap within 4 s
            final boolean canDone = options.optBoolean("control") && vk != null && vk.optBoolean("canDone");
            String project = options.optString("project", "").trim().toLowerCase(java.util.Locale.getDefault()), due = options.optString("due", "all");
            long until = due.equals("overdue") ? now : due.equals("today") ? dayStartOf(now) + 86400000L : due.equals("week") ? now + 7 * 86400000L : Long.MAX_VALUE;
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 30) / 40);
            int limit = Math.min(fit, Math.max(1, Math.min(100, options.optInt("limit", 20))));
            ArrayList<JSONObject> list = new ArrayList<JSONObject>();
            if (all != null) for (int i = 0; i < all.length() && list.size() < limit; i++) { JSONObject t = all.optJSONObject(i); if (t == null) continue;
                Long sent = vkDone.get(t.optLong("id")); if (sent != null && android.os.SystemClock.elapsedRealtime() - sent < 30000) continue; // shows again if it failed
                if (project.length() > 0 && !t.optString("project").toLowerCase(java.util.Locale.getDefault()).equals(project) && !String.valueOf(t.opt("projectId")).equals(project)) continue;
                if (until != Long.MAX_VALUE && (t.isNull("due") || t.optLong("due") >= until)) continue;
                list.add(t); }
            String key = list.toString() + canDone + vkArmed + now / 60000 + (vk == null ? "-" : vk.optString("error") + vk.optBoolean("configured")) + box.getHeight(); if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            String title = options.has("title") && !options.isNull("title") ? options.optString("title") : "Vikunja"; if (caption.getContentDescription() == null) caption.setVisibility(GONE); if (title.length() > 0) skyHeader(title, 0xff818cf8);
            if (vk == null || vk.length() == 0) { content.addView(outer.pageText("Carregando...", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { String err = vk.isNull("error") ? "" : vk.optString("error"); content.addView(outer.pageText(!vk.optBoolean("configured") ? "Configure o Vikunja em Configurações › Geral" : err.length() > 0 && vk.isNull("updated") ? err : "Nenhuma tarefa aberta", 13, 0xff91a8be, false)); return; }
            String[] dots = VK_PRIORITY.split(",");
            for (final JSONObject t : list) {
                final long id = t.optLong("id"); boolean late = !t.isNull("due") && t.optLong("due") < now; int priority = Math.max(0, Math.min(5, t.optInt("priority")));
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(6), 0, outer.activity.dp(6), 0); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(38)); rs.topMargin = outer.activity.dp(2); content.addView(row, rs);
                if (id == vkArmed) outer.activity.background(row, outer.activity.shape(0x296366f1, 0));
                View dot = new View(outer.activity); if (priority > 0) { android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor((int)Long.parseLong(dots[priority].substring(2), 16)); outer.activity.background(dot, c); }
                LayoutParams ds = new LayoutParams(outer.activity.dp(8), outer.activity.dp(8)); ds.rightMargin = outer.activity.dp(8); row.addView(dot, ds);
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); row.addView(text, new LayoutParams(0, -2, 1));
                TextView name = outer.pageText(t.optString("title"), 14, 0xffedf5ff, false); name.setSingleLine(true); name.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(name);
                String meta = id == vkArmed ? "Toque de novo para marcar como feita" : vkMeta(t, now);
                if (meta.length() > 0) { TextView m = outer.pageText(meta, 11, late && id != vkArmed ? 0xfff87171 : 0xff91a8be, false); m.setSingleLine(true); m.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(m); }
                row.setClickable(true); row.setOnClickListener(new OnClickListener() { public void onClick(View v) {
                    if (!canDone) { Toast.makeText(outer.activity, "Marcar tarefas está desativado: ative \"Marcar tarefas como feitas pelo telefone\" no widget", Toast.LENGTH_LONG).show(); return; }
                    if (vkArmed != id) { vkArmed = id; vkArmedAt = android.os.SystemClock.elapsedRealtime(); }
                    else { vkArmed = -1; vkDone.put(id, android.os.SystemClock.elapsedRealtime()); outer.activity.send("vikunja", String.valueOf(id), "done", null, null); } // hidden here at once; the bridge's next list agrees
                    contentKey = ""; if (outer.payload != null) refresh(outer.payload); } });
            }
        }

        String vkMeta(JSONObject t, long now) {
            StringBuilder b = new StringBuilder();
            for (String part : new String[] { t.optString("project", ""), t.isNull("due") ? "" : relDue(t.optLong("due"), now), t.optDouble("percentDone", 0) > 0 ? Math.round(t.optDouble("percentDone") * 100) + "%" : "" })
                if (part.length() > 0) b.append(b.length() > 0 ? " · " : "").append(part);
            return b.toString();
        }

        String relDue(long due, long now) {
            long ms = Math.abs(due - now); if (ms < 60000) return "agora";
            String dur = ms < 3600000 ? ms / 60000 + " min" : ms < 86400000 ? ms / 3600000 + " h" : ms / 86400000 + " d";
            return due > now ? "em " + dur : "há " + dur;
        }

        // ---- AI sessions, after the original's W.sessions (list part): status dot, tool badge, title and folder, how long
        void renderSessions(JSONObject data) {
            JSONObject work = data.optJSONObject("work"); JSONArray all = work == null ? null : work.optJSONArray("sessions"); long now = outer.nowMillis();
            float d = outer.activity.getResources().getDisplayMetrics().density; int fit = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 34) / 42);
            ArrayList<JSONObject> list = new ArrayList<JSONObject>(); if (all != null) for (int i = 0; i < all.length(); i++) if (all.optJSONObject(i) != null) list.add(all.optJSONObject(i));
            java.util.Collections.sort(list, new java.util.Comparator<JSONObject>() { public int compare(JSONObject a, JSONObject b) { int x = sessionOrder(a.optString("status")), y = sessionOrder(b.optString("status")); return x != y ? x - y : Long.signum(b.optLong("since") - a.optLong("since")); } });
            String key = list.toString() + fit + now / 20000; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            int busy = 0, waiting = 0, idle = 0, done = 0; for (JSONObject s : list) { String st = s.optString("status"); if (st.equals("busy") || st.equals("shell")) busy++; else if (st.equals("waiting")) waiting++; else if (st.equals("idle")) idle++; else done++; }
            TextView sum = skyHeader("Sessões", 0xffd97757);
                sum.setText(work == null ? "" : list.isEmpty() ? "nenhuma sessão aberta" : dots(busy > 0 ? busy + " em andamento" : "", waiting > 0 ? waiting + " esperando" : "", idle > 0 ? idle + " ociosa" + (idle > 1 ? "s" : "") : "", done > 0 ? done + " concluída" + (done > 1 ? "s" : "") : ""));
            if (work == null) { content.addView(outer.pageText("Aguardando dados...", 13, 0xff91a8be, false)); return; }
            if (list.isEmpty()) { content.addView(outer.pageText("Nenhuma sessão de IA aberta", 13, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(fit, list.size()); i++) { JSONObject s = list.get(i); String st = s.optString("status"); boolean wait = st.equals("waiting");
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); row.setPadding(outer.activity.dp(10), 0, outer.activity.dp(10), 0); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(40)); rs.topMargin = outer.activity.dp(4); content.addView(row, rs);
                android.graphics.drawable.GradientDrawable bg = new android.graphics.drawable.GradientDrawable(); bg.setCornerRadius(outer.activity.dp(10)); bg.setColor(wait ? 0x1aef4444 : 0x09ffffff); bg.setStroke(outer.activity.dp(1), wait ? 0x73ef4444 : 0x00000000); outer.activity.background(row, bg);
                // no View.setAlpha on API 10: idle rows get dimmer colours instead
                View dot = new View(outer.activity); android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor(sessionColor(st)); outer.activity.background(dot, c); LayoutParams ds = new LayoutParams(outer.activity.dp(8), outer.activity.dp(8)); ds.rightMargin = outer.activity.dp(8); row.addView(dot, ds);
                String tool = s.optString("tool"); TextView badge = outer.activity.text(tool.length() > 0 ? tool.substring(0, 1).toUpperCase(java.util.Locale.US) : "?", 11, quotaColor(tool), true); badge.setGravity(Gravity.CENTER); row.addView(badge, new LayoutParams(outer.activity.dp(16), -2));
                LinearLayout text = new LinearLayout(outer.activity); text.setOrientation(VERTICAL); text.setPadding(outer.activity.dp(6), 0, 0, 0); row.addView(text, new LayoutParams(0, -2, 1));
                String title = s.isNull("title") || s.optString("title").length() == 0 ? s.optString("project", s.optString("name")) : s.optString("title"); String folder = s.isNull("title") || s.optString("title").length() == 0 ? "" : s.optString("project");
                TextView nm = outer.pageText(title, 13, st.equals("idle") ? 0xff9fb0c2 : 0xffedf5ff, true); nm.setSingleLine(true); nm.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(nm);
                String detail = dots(s.isNull("model") ? "" : s.optString("model"), s.isNull("effort") ? "" : s.optString("effort")); if (detail.length() == 0) detail = sessionText(st);
                TextView meta = outer.pageText(dots(folder, detail), 10, 0xff91a8be, false); meta.setSingleLine(true); meta.setEllipsize(android.text.TextUtils.TruncateAt.END); text.addView(meta);
                TextView age = outer.pageText(shortAge(now - s.optLong("since")), 11, wait ? 0xfffca5a5 : st.equals("busy") ? 0xfffcd34d : 0xff91a8be, false); age.setPadding(outer.activity.dp(8), 0, 0, 0); row.addView(age);
            }
        }

        int sessionOrder(String s) { return s.equals("waiting") ? 0 : s.equals("busy") ? 1 : s.equals("shell") ? 2 : s.equals("idle") ? 3 : 4; }

        int sessionColor(String s) { return s.equals("busy") ? 0xfff59e0b : s.equals("shell") ? 0xff60a5fa : s.equals("waiting") ? 0xffef4444 : s.equals("completed") || s.equals("stopped") ? 0xff22c55e : s.equals("failed") ? 0xffef4444 : 0xff6b7280; }

        String sessionText(String s) { return s.equals("busy") ? "trabalhando" : s.equals("waiting") ? "esperando" : s.equals("shell") ? "shell" : s.equals("completed") ? "concluída" : s.equals("failed") ? "falhou" : s.equals("stopped") ? "parada" : s.equals("idle") ? "ociosa" : "desconhecido"; }

        String shortAge(long ms) { long s = Math.max(0, ms / 1000); return s < 60 ? "agora" : s < 3600 ? s / 60 + " min" : s < 86400 ? s / 3600 + " h" : s / 86400 + " d"; }

        // ---- GitHub, after the original's W.github: review requests and my pull requests with CI dot, repo, title and review state
        void renderGithub(JSONObject data) {
            JSONObject work = data.optJSONObject("work"), g = work == null ? null : work.optJSONObject("github");
            float d = outer.activity.getResources().getDisplayMetrics().density; int rows = Math.max(1, (int)((box.getHeight() - box.getPaddingTop() - box.getPaddingBottom()) / d - 92) / 25);
            String key = (g == null ? "-" : g.toString()) + rows; if (key.equals(contentKey)) return; contentKey = key; content.removeAllViews();
            TextView sub = skyHeader("GitHub", 0xffc9d1d9);
            if (g == null || g.isNull("notifications")) { content.addView(outer.pageText("GitHub indisponível", 13, 0xff91a8be, false)); return; }
            int n = g.optInt("notifications"); sub.setText((g.isNull("user") ? "" : "@" + g.optString("user") + "   ") + "sino " + (n >= 50 ? "50+" : String.valueOf(n)));
            JSONArray rev = g.optJSONArray("reviewRequests"), mine = g.optJSONArray("myPrs"); int nRev = rev == null ? 0 : rev.length(), nMine = mine == null ? 0 : mine.length();
            int showRev = Math.min(Math.max(nRev, 1), Math.max(1, rows / 2));
            githubSection("Revisões pedidas", g.optInt("reviews", nRev), rev, showRev, false, "Nenhuma revisão pedida");
            githubSection("Meus pull requests", g.optInt("pullRequests", nMine), mine, Math.max(1, rows - showRev), true, "Nenhum pull request aberto");
            if (!g.isNull("error") && g.optString("error").length() > 0) { TextView e = outer.pageText("GitHub: " + g.optString("error"), 11, 0xfffca5a5, false); content.addView(e); }
        }

        void githubSection(String title, int count, JSONArray prs, int max, boolean mine, String empty) {
            LinearLayout head = new LinearLayout(outer.activity); LayoutParams hs = new LayoutParams(-1, -2); hs.topMargin = outer.activity.dp(6); content.addView(head, hs);
            head.addView(outer.pageText(title.toUpperCase(java.util.Locale.getDefault()), 10, 0xff91a8be, true), new LayoutParams(0, -2, 1)); head.addView(outer.pageText(String.valueOf(count), 11, 0xffedf5ff, true));
            if (prs == null || prs.length() == 0) { content.addView(outer.pageText(empty, 12, 0xff91a8be, false)); return; }
            for (int i = 0; i < Math.min(max, prs.length()); i++) { JSONObject p = prs.optJSONObject(i); if (p == null) continue;
                LinearLayout row = new LinearLayout(outer.activity); row.setGravity(Gravity.CENTER_VERTICAL); LayoutParams rs = new LayoutParams(-1, outer.activity.dp(22)); rs.topMargin = outer.activity.dp(3); content.addView(row, rs);
                String ci = p.isNull("ci") ? "" : p.optString("ci"); int cc = ci.equals("SUCCESS") ? 0xff4ade80 : ci.equals("FAILURE") || ci.equals("ERROR") ? 0xfff87171 : ci.equals("PENDING") || ci.equals("EXPECTED") ? 0xfffbbf24 : 0xff6b7280;
                if (mine) { View dot = new View(outer.activity); android.graphics.drawable.GradientDrawable c = new android.graphics.drawable.GradientDrawable(); c.setShape(android.graphics.drawable.GradientDrawable.OVAL); c.setColor(cc); outer.activity.background(dot, c); LayoutParams ds = new LayoutParams(outer.activity.dp(8), outer.activity.dp(8)); ds.rightMargin = outer.activity.dp(7); row.addView(dot, ds); }
                String repo = p.optString("repo"); TextView rp = outer.pageText(repo.substring(repo.indexOf('/') + 1) + " #" + p.optInt("number"), 12, 0xff91a8be, false); rp.setSingleLine(true); rp.setEllipsize(android.text.TextUtils.TruncateAt.END); rp.setPadding(0, 0, outer.activity.dp(7), 0); row.addView(rp, new LayoutParams(-2, -2));
                TextView tt = outer.pageText(p.optString("title"), 12, 0xffedf5ff, false); tt.setSingleLine(true); tt.setEllipsize(android.text.TextUtils.TruncateAt.END); if (p.optBoolean("draft")) { tt.setTextColor(0xff91a8be); tt.setTypeface(null, android.graphics.Typeface.ITALIC); } row.addView(tt, new LayoutParams(0, -2, 1));
                String rv = p.isNull("review") ? "" : p.optString("review"); if (rv.equals("APPROVED") || rv.equals("CHANGES_REQUESTED")) { TextView chip = outer.activity.text(rv.equals("APPROVED") ? "aprovado" : "mudanças", 10, rv.equals("APPROVED") ? 0xff86efac : 0xfffca5a5, false); chip.setPadding(outer.activity.dp(5), outer.activity.dp(1), outer.activity.dp(5), outer.activity.dp(1)); outer.activity.background(chip, outer.activity.shape(rv.equals("APPROVED") ? 0x264ade80 : 0x26f87171, 0)); row.addView(chip); }
            }
        }
}
