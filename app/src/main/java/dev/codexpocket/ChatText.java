package dev.codexpocket;

import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.BackgroundColorSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ChatText {
    private static final Pattern INLINE = Pattern.compile("`([^`]+)`|\\*\\*([^*]+)\\*\\*");
    private ChatText() {}

    static CharSequence format(String text) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        boolean code = false;
        for (String original : text.split("\n", -1)) {
            if (original.startsWith("```")) {
                code = !code;
                continue;
            }
            if (out.length() > 0) out.append('\n');
            int start = out.length();
            if (code) {
                out.append(original);
                codeStyle(out, start);
                continue;
            }
            boolean heading = original.matches("^#{1,6} .*");
            String line = heading ? original.replaceFirst("^#{1,6} ", "") : original;
            if (line.startsWith("- ") || line.startsWith("* ")) line = "• " + line.substring(2);
            Matcher matcher = INLINE.matcher(line);
            int cursor = 0;
            while (matcher.find()) {
                out.append(line, cursor, matcher.start());
                int item = out.length();
                if (matcher.group(1) != null) {
                    out.append(matcher.group(1));
                    codeStyle(out, item);
                } else {
                    out.append(matcher.group(2));
                    out.setSpan(new StyleSpan(Typeface.BOLD), item, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
                }
                cursor = matcher.end();
            }
            out.append(line, cursor, line.length());
            if (heading) out.setSpan(new StyleSpan(Typeface.BOLD), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        return out;
    }

    private static void codeStyle(SpannableStringBuilder out, int start) {
        if (start == out.length()) return;
        out.setSpan(new TypefaceSpan("monospace"), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new ForegroundColorSpan(0xffa7d1ff), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        out.setSpan(new BackgroundColorSpan(0xff34343a), start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
    }
}
