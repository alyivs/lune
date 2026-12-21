package app.lune;

import android.content.Context;
import android.net.Uri;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONException;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;

/** In Danbooru popular posts: how many days, weeks or months to combine in the image download sheet, and how many posts of each. */
final class PopularRange {
    interface Chosen {
        void onChosen(JSONObject rule);
    }

    static final int[] TOPS = {20, 50, 100, 200};
    private static final String[][] UNITS = {{"day", "days"}, {"week", "weeks"}, {"month", "months"}};
    /** Enough for ten years of days; beyond that the site couldn't handle it. */
    private static final int MAX = 3650;

    /** What was chosen last time, while the app is open. */
    private static int lastScale = -1;
    private static int lastCount = 7;
    private static int lastTop = 1;
    /** Last loaded interval: "Next" continues from there. */
    private static LocalDate lastFrom;
    private static LocalDate lastTo;

    static final String[] DICE = {"Year", "Month", "Week"};
    private static final java.util.Random RANDOM = new java.util.Random();

    /**
     * Draws another period (year, month or week, per Store.popDice) between 2006 and today and makes it the last
     * chosen one. A year becomes twelve months, a month and a week become days.
     */
    static JSONObject roll(Context context) {
        int unit = Store.popDice(context);
        LocalDate today = LocalDate.now();
        LocalDate from;
        LocalDate to;
        int scale;
        for (int tries = 0; ; tries++) {
            if (unit == 2) {
                from = LocalDate.of(FIRST_YEAR, 1, 1).plusDays(RANDOM.nextInt((int) java.time.temporal.ChronoUnit.DAYS.between(LocalDate.of(FIRST_YEAR, 1, 1), today.minusDays(6)) + 1));
                to = from.plusDays(6);
            } else {
                int year = FIRST_YEAR + RANDOM.nextInt(today.getYear() - FIRST_YEAR + 1);
                int month = unit == 0 ? 1 : 1 + RANDOM.nextInt(year == today.getYear() ? today.getMonthValue() : 12);
                from = LocalDate.of(year, month, 1);
                to = unit == 0 ? LocalDate.of(year, 12, 31) : from.withDayOfMonth(from.lengthOfMonth());
            }
            if (to.isAfter(today)) {
                to = today;
            }
            // Doesn't repeat what just came out, unless that's all there is.
            if (!from.equals(lastFrom) || tries > 8) {
                break;
            }
        }
        scale = unit == 0 ? 2 : 0;
        int n = (int) Math.min(MAX, periods(from, to, scale));
        lastScale = scale;
        lastCount = n;
        lastFrom = from;
        lastTo = to;
        try {
            return new JSONObject().put("k", "pop").put("s", DanbooruSite.SCALES[scale]).put("d", to.toString())
                    .put("n", TOPS[lastTop]).put("now", 1).put("last", n).put("per", 0);
        } catch (JSONException e) {
            return null;
        }
    }

    /** From the dice: how many periods and of what size, scattered between 2006 and today. */
    static final String[] MIX = {"A month from each year", "A week from each year", "A day from each year",
            "12 random months", "12 random weeks", "12 random days"};

    /** Periods drawn across all years, without joining in sequence: each one is a popular page. */
    static JSONObject scatter(Context context) {
        int mode = Store.popMix(context);
        int scale = mode % 3 == 0 ? 2 : mode % 3 == 1 ? 1 : 0;
        LocalDate today = LocalDate.now();
        LocalDate first = LocalDate.of(FIRST_YEAR, 1, 1);
        org.json.JSONArray dates = new org.json.JSONArray();
        if (mode < 3) {
            for (int y = FIRST_YEAR; y <= today.getYear(); y++) {
                LocalDate from = LocalDate.of(y, 1, 1);
                LocalDate to = y == today.getYear() ? today : LocalDate.of(y, 12, 31);
                dates.put(from.plusDays(RANDOM.nextInt((int) java.time.temporal.ChronoUnit.DAYS.between(from, to) + 1)).toString());
            }
        } else {
            int span = (int) java.time.temporal.ChronoUnit.DAYS.between(first, today) + 1;
            java.util.TreeSet<LocalDate> picked = new java.util.TreeSet<>();
            while (picked.size() < 12) {
                picked.add(first.plusDays(RANDOM.nextInt(span)));
            }
            for (LocalDate d : picked) {
                dates.put(d.toString());
            }
        }
        try {
            return new JSONObject().put("k", "pop").put("s", DanbooruSite.SCALES[scale]).put("d", today.toString()).put("ds", dates)
                    .put("n", TOPS[lastTop]).put("now", 1).put("last", dates.length()).put("per", 0);
        } catch (JSONException e) {
            return null;
        }
    }

    /** The rolled period in a few characters: "2013", "03/2013" or "05/03/2013". */
    static String rolled() {
        if (lastFrom == null) {
            return "Year";
        }
        return describe(lastFrom, lastTo).replace("Year ", "");
    }

    private PopularRange() {
    }

    /** The rule the sheet uses for this page: open period and date, still with only one period. */
    static JSONObject rule(String pageUrl) {
        int scale = DanbooruSite.scale(pageUrl);
        if (scale < 0) {
            return null;
        }
        try {
            return new JSONObject().put("k", "pop").put("s", DanbooruSite.SCALES[scale]).put("d", date(pageUrl).toString())
                    .put("n", TOPS[lastTop]).put("now", 1).put("last", 1).put("per", 0);
        } catch (JSONException e) {
            return null;
        }
    }

    static boolean is(JSONObject rule) {
        return rule != null && "pop".equals(rule.optString("k"));
    }

    /** "30 days" */
    static String span(JSONObject rule, int count) {
        String s = rule.optString("s");
        int scale = -1;
        for (int i = 0; i < DanbooruSite.SCALES.length; i++) {
            if (DanbooruSite.SCALES[i].equals(s)) {
                scale = i;
                break;
            }
        }
        return count + " " + UNITS[Math.max(0, scale)][count == 1 ? 0 : 1];
    }

    private static LocalDate date(String pageUrl) {
        String raw = Uri.parse(pageUrl).getQueryParameter("date");
        try {
            return raw == null || raw.length() < 10 ? LocalDate.now() : LocalDate.parse(raw.substring(0, 10));
        } catch (RuntimeException e) {
            return LocalDate.now();
        }
    }

    private static LocalDate back(LocalDate from, int scale, int steps) {
        return scale == 2 ? from.withDayOfMonth(1).minusMonths(steps) : from.minusDays((long) steps * (scale == 1 ? 7 : 1));
    }

    /** Cached formatters: previously each panel redraw created a new DateTimeFormatter. */
    private static final DateTimeFormatter MONTH_YEAR = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final DateTimeFormatter DAY_MONTH_YEAR = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    /** Popular starts in 2006: the calendar doesn't let you choose earlier. */
    private static final int FIRST_YEAR = 2006;

    /** Half of the date bar: tapping opens Android's calendar, where tapping the year shows the list of years. */
    private static final class DateCard {
        final LinearLayout box;
        final TextView value;
        LocalDate date;

        DateCard(Context context, String title, Runnable changed) {
            box = new LinearLayout(context);
            box.setGravity(Gravity.CENTER);
            box.setPadding(Palette.dp(context, 4), Palette.dp(context, 8), Palette.dp(context, 4), Palette.dp(context, 8));
            value = BrowserSheets.label(context, "", 13, Palette.dim, false);
            value.setFontFeatureSettings("tnum");
            value.setPaintFlags(value.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            box.addView(value);
            box.setOnClickListener(v -> {
                android.app.DatePickerDialog pick = new android.app.DatePickerDialog(context, android.R.style.Theme_DeviceDefault_Dialog_Alert,
                        (view, y, m, d) -> {
                            date = LocalDate.of(y, m + 1, d);
                            changed.run();
                        }, date.getYear(), date.getMonthValue() - 1, date.getDayOfMonth());
                pick.getDatePicker().setMinDate(LocalDate.of(FIRST_YEAR, 1, 1).atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli());
                pick.getDatePicker().setMaxDate(System.currentTimeMillis());
                pick.show();
            });
        }

        void show(int scale) {
            value.setText(date.format(scale == 2 ? MONTH_YEAR : DAY_MONTH_YEAR));
        }
    }

    /** How many periods fit from from to to, counting both. */
    private static long periods(LocalDate from, LocalDate to, int scale) {
        if (scale == 2) {
            return java.time.temporal.ChronoUnit.MONTHS.between(from.withDayOfMonth(1), to.withDayOfMonth(1)) + 1;
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(from, to);
        return scale == 1 ? days / 7 + 1 : days + 1;
    }

    /** Rounded strip, no title: each row of the sheet is one. */
    private static LinearLayout strip(Context context, LinearLayout parent, int topDp) {
        LinearLayout box = new LinearLayout(context);
        box.setOrientation(LinearLayout.VERTICAL);
        box.setBackground(Palette.roundRect(Palette.alpha(Palette.text, 0x0A), 0, 0, Palette.dp(context, 16)));
        box.setClipToOutline(true);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.topMargin = Palette.dp(context, topDp);
        parent.addView(box, lp);
        return box;
    }

    /** A whole year: from 01/01 to 12/31 (the current year only goes up to today). */
    private static void setYear(DateCard[] cards, int year) {
        LocalDate end = LocalDate.of(year, 12, 31);
        cards[0].date = LocalDate.of(year, 1, 1);
        cards[1].date = end.isAfter(LocalDate.now()) ? LocalDate.now() : end;
    }

    private static boolean wholeYear(LocalDate a, LocalDate b) {
        LocalDate end = LocalDate.of(a.getYear(), 12, 31);
        return a.getDayOfYear() == 1 && b.getYear() == a.getYear()
                && (b.equals(end) || b.equals(LocalDate.now()));
    }

    private static boolean wholeMonth(LocalDate a, LocalDate b) {
        return a.getDayOfMonth() == 1 && a.getYear() == b.getYear() && a.getMonth() == b.getMonth()
                && (b.equals(a.withDayOfMonth(a.lengthOfMonth())) || b.equals(LocalDate.now()));
    }

    /** Shifts the interval to the next (or previous) year or month; other intervals shift by the same length. */
    private static void shift(DateCard[] cards, int dir) {
        LocalDate a = cards[0].date;
        LocalDate b = cards[1].date;
        LocalDate today = LocalDate.now();
        LocalDate na;
        LocalDate nb;
        if (wholeYear(a, b)) {
            na = LocalDate.of(a.getYear() + dir, 1, 1);
            nb = LocalDate.of(na.getYear(), 12, 31);
        } else if (wholeMonth(a, b)) {
            na = a.plusMonths(dir);
            nb = na.withDayOfMonth(na.lengthOfMonth());
        } else {
            long len = java.time.temporal.ChronoUnit.DAYS.between(a, b) + 1;
            na = a.plusDays(dir * len);
            nb = b.plusDays(dir * len);
        }
        if (na.isAfter(today) || nb.isBefore(LocalDate.of(FIRST_YEAR, 1, 1))) {
            return;
        }
        cards[0].date = na.isBefore(LocalDate.of(FIRST_YEAR, 1, 1)) ? LocalDate.of(FIRST_YEAR, 1, 1) : na;
        cards[1].date = nb.isAfter(today) ? today : nb;
    }

    private static String describe(LocalDate a, LocalDate b) {
        if (wholeYear(a, b)) {
            return "Year " + a.getYear();
        }
        if (wholeMonth(a, b)) {
            return a.format(MONTH_YEAR);
        }
        long days = java.time.temporal.ChronoUnit.DAYS.between(a, b) + 1;
        return days + (days == 1 ? " day" : " days");
    }

    /** Choice of one option among a few: text only; the selected one gets a soft accent-colored background. */
    private static TextView option(Context context, String text, Runnable tap) {
        TextView tv = BrowserSheets.label(context, text, 13, Palette.dim, false);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setPadding(Palette.dp(context, 12), 0, Palette.dp(context, 12), 0);
        tv.setOnClickListener(v -> tap.run());
        Palette.springy(tv);
        return tv;
    }

    private static void mark(Context context, TextView tv, boolean on) {
        if (tv.isSelected() == on) {
            return;
        }
        tv.setSelected(on);
        tv.setTextColor(on ? Palette.accent : Palette.dim);
        tv.setTypeface(null, on ? android.graphics.Typeface.BOLD : android.graphics.Typeface.NORMAL);
        tv.setBackground(on ? Palette.roundRect(Palette.alpha(Palette.accent, 0x26), 0, 0, Palette.dp(context, 15)) : null);
    }

    /** Row with the name on the left and the options on the right. */
    private static LinearLayout choiceRow(Context context, String name, TextView[] options) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView label = BrowserSheets.label(context, name, 13, Palette.text, false);
        row.addView(label, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        for (TextView option : options) {
            row.addView(option, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.WRAP_CONTENT, Palette.dp(context, 30)));
        }
        row.setPadding(0, Palette.dp(context, 6), 0, Palette.dp(context, 6));
        return row;
    }

    private static BrowserIcon arrow(Context context, int kind, String description, Runnable tap) {
        BrowserIcon icon = new BrowserIcon(context, kind, Palette.text);
        icon.setThin();
        icon.setContentDescription(description);
        icon.setPadding(Palette.dp(context, 10), Palette.dp(context, 10), Palette.dp(context, 10), Palette.dp(context, 10));
        icon.setOnClickListener(v -> tap.run());
        Palette.springy(icon);
        return icon;
    }

    static void show(Context context, String pageUrl, Chosen chosen) {
        int[] scale = {lastScale >= 0 ? lastScale : Math.max(0, DanbooruSite.scale(pageUrl))};
        int[] top = {lastTop};
        LocalDate opened = date(pageUrl);
        LocalDate[] range = lastFrom != null ? new LocalDate[]{lastFrom, lastTo} : new LocalDate[]{back(opened, scale[0], lastCount - 1), opened};
        long[] count = {0};
        int side = Palette.dp(context, 6);
        int thisYear = LocalDate.now().getYear();

        android.app.Dialog dialog = BrowserSheets.dockDialog(context);
        LinearLayout root = BrowserSheets.dockContainer(context);
        LinearLayout header = new LinearLayout(context);
        BrowserSheets.dockHeader(context, header, "Popular", dialog::dismiss, null);
        root.addView(header, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        LinearLayout col = new LinearLayout(context);
        col.setOrientation(LinearLayout.VERTICAL);
        col.setPadding(side, 0, side, 0);
        root.addView(col);

        DateCard[] cards = new DateCard[2];
        WheelView[] wheels = new WheelView[2];
        TextView big = BrowserSheets.label(context, "", 22, Palette.text, true);
        big.setFontFeatureSettings("tnum");
        TextView go = BrowserSheets.pillButton(context, "", Palette.accent, () -> { });
        TextView[] scaleOptions = new TextView[3];
        TextView[] topOptions = new TextView[TOPS.length];
        Runnable paint = () -> {
            if (cards[0].date.isAfter(cards[1].date)) {
                LocalDate swap = cards[0].date;
                cards[0].date = cards[1].date;
                cards[1].date = swap;
            }
            range[0] = cards[0].date;
            range[1] = cards[1].date;
            cards[0].show(scale[0]);
            cards[1].show(scale[0]);
            count[0] = periods(range[0], range[1], scale[0]);
            big.setText(describe(range[0], range[1]));
            boolean all = range[0].equals(LocalDate.of(FIRST_YEAR, 1, 1)) && range[1].equals(LocalDate.now());
            if (all) {
                wheels[0].setSelected(0);
                wheels[1].setSelected(0);
            } else if (wholeYear(range[0], range[1])) {
                wheels[0].setSelected(thisYear - range[0].getYear() + 1);
                wheels[1].setSelected(0);
            } else if (wholeMonth(range[0], range[1])) {
                wheels[0].setSelected(thisYear - range[0].getYear() + 1);
                wheels[1].setSelected(range[0].getMonthValue());
            }
            for (int i = 0; i < scaleOptions.length; i++) {
                mark(context, scaleOptions[i], i == scale[0]);
            }
            for (int i = 0; i < topOptions.length; i++) {
                mark(context, topOptions[i], i == top[0]);
            }
            int n = (int) Math.min(MAX, count[0]);
            go.setText("Load " + n + " " + UNITS[scale[0]][n == 1 ? 0 : 1]);
        };
        // Choosing the start already moves the end to the last day of that year; it can be changed later.
        cards[0] = new DateCard(context, "", () -> {
            LocalDate end = LocalDate.of(cards[0].date.getYear(), 12, 31);
            cards[1].date = end.isAfter(LocalDate.now()) ? LocalDate.now() : end;
            paint.run();
        });
        cards[1] = new DateCard(context, "", paint);
        cards[0].date = range[0];
        cards[1].date = range[1];

        // Period: what is selected, the exact dates (tappable) and the arrows for the next one.
        LinearLayout head = new LinearLayout(context);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout titles = new LinearLayout(context);
        titles.setOrientation(LinearLayout.VERTICAL);
        titles.addView(big);
        LinearLayout dates = new LinearLayout(context);
        dates.setGravity(Gravity.CENTER_VERTICAL);
        dates.addView(cards[0].box);
        TextView to = BrowserSheets.label(context, "to", 12, Palette.dim, false);
        dates.addView(to);
        dates.addView(cards[1].box);
        titles.addView(dates);
        head.addView(titles, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(arrow(context, BrowserIcon.BACK, "Previous period", () -> {
            shift(cards, -1);
            paint.run();
        }), new LinearLayout.LayoutParams(Palette.dp(context, 40), Palette.dp(context, 40)));
        head.addView(arrow(context, BrowserIcon.FORWARD, "Next period", () -> {
            shift(cards, 1);
            paint.run();
        }), new LinearLayout.LayoutParams(Palette.dp(context, 40), Palette.dp(context, 40)));
        col.addView(head);

        // Year and month wheels: "All" and "Whole year" open the entire interval.
        String[] yearNames = new String[thisYear - FIRST_YEAR + 2];
        yearNames[0] = "All";
        for (int i = 1; i < yearNames.length; i++) {
            yearNames[i] = Integer.toString(thisYear - (i - 1));
        }
        String[] monthNames = new String[13];
        monthNames[0] = "Whole year";
        for (int m = 1; m <= 12; m++) {
            String n = java.time.Month.of(m).getDisplayName(java.time.format.TextStyle.FULL, new java.util.Locale("pt", "BR"));
            monthNames[m] = n.substring(0, 1).toUpperCase(java.util.Locale.ROOT) + n.substring(1);
        }
        int startYear = wholeYear(range[0], range[1]) || wholeMonth(range[0], range[1]) ? thisYear - range[0].getYear() + 1 : 0;
        int startMonth = wholeMonth(range[0], range[1]) ? range[0].getMonthValue() : 0;
        wheels[0] = new WheelView(context, yearNames, startYear, 34, 3, 16f, false);
        wheels[1] = new WheelView(context, monthNames, startMonth, 34, 3, 16f, false);
        for (WheelView w : wheels) {
            w.setInk(Palette.text);
        }
        Runnable fromWheels = () -> {
            int y = wheels[0].selected();
            int m = wheels[1].selected();
            LocalDate today = LocalDate.now();
            if (y == 0) {
                cards[0].date = LocalDate.of(FIRST_YEAR, 1, 1);
                cards[1].date = today;
                scale[0] = 2;
            } else if (m == 0) {
                setYear(cards, thisYear - (y - 1));
            } else {
                LocalDate first = LocalDate.of(thisYear - (y - 1), m, 1);
                if (first.isAfter(today)) {
                    first = today.withDayOfMonth(1);
                }
                cards[0].date = first;
                LocalDate end = first.withDayOfMonth(first.lengthOfMonth());
                cards[1].date = end.isAfter(today) ? today : end;
            }
            paint.run();
        };
        wheels[0].setOnPick(i -> fromWheels.run());
        wheels[1].setOnPick(i -> fromWheels.run());
        LinearLayout wheelRow = new LinearLayout(context);
        wheelRow.addView(wheels[0], new LinearLayout.LayoutParams(0, wheels[0].wheelHeight(), 1f));
        wheelRow.addView(wheels[1], new LinearLayout.LayoutParams(0, wheels[1].wheelHeight(), 1f));
        LinearLayout.LayoutParams wheelLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wheelLp.topMargin = Palette.dp(context, 8);
        col.addView(wheelRow, wheelLp);

        for (int i = 0; i < 3; i++) {
            int index = i;
            scaleOptions[i] = option(context, DanbooruSite.SCALE_NAMES[i], () -> {
                scale[0] = index;
                paint.run();
            });
        }
        col.addView(choiceRow(context, "Group by", scaleOptions));
        for (int i = 0; i < TOPS.length; i++) {
            int index = i;
            topOptions[i] = option(context, Integer.toString(TOPS[i]), () -> {
                top[0] = index;
                paint.run();
            });
        }
        col.addView(choiceRow(context, "Top of each", topOptions));

        go.setOnClickListener(v -> {
            int n = (int) Math.min(MAX, count[0]);
            if (n < 1) {
                return;
            }
            dialog.dismiss();
            lastScale = scale[0];
            lastCount = n;
            lastTop = top[0];
            lastFrom = range[0];
            lastTo = range[1];
            try {
                chosen.onChosen(new JSONObject().put("k", "pop").put("s", DanbooruSite.SCALES[scale[0]]).put("d", range[1].toString())
                        .put("n", TOPS[top[0]]).put("now", 1).put("last", n).put("per", 0));
            } catch (JSONException ignored) {
            }
        });
        LinearLayout.LayoutParams goLp = new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, Palette.dp(context, 46));
        goLp.setMargins(side, Palette.dp(context, 12), side, Palette.dp(context, 6));
        root.addView(go, goLp);

        paint.run();
        BrowserSheets.presentDock(dialog, root, 0x8C);
    }
}
