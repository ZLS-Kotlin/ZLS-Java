package com.zephy.zls;

import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.util.FormattedCharSink;

public final class TooltipText {
    private static final int HEX_LENGTH = 6;

    private TooltipText() {
    }

    public static boolean contains(FormattedCharSequence text, String marker) {
        return !text.accept(new MarkerSink(marker));
    }

    public static boolean hasDarkHexColor(FormattedCharSequence text) {
        return !text.accept(new DarkHexColorSink());
    }

    private static final class MarkerSink implements FormattedCharSink {
        private final String marker;
        private int matched;

        private MarkerSink(String marker) {
            this.marker = marker;
        }

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            if (codePoint != this.marker.charAt(this.matched)) this.matched = 0;
            if (codePoint == this.marker.charAt(this.matched)) this.matched++;
            return this.matched < this.marker.length();
        }
    }

    private static final class DarkHexColorSink implements FormattedCharSink {
        private int digits = -1;
        private int color;

        @Override
        public boolean accept(int index, Style style, int codePoint) {
            if (codePoint == '#') {
                this.digits = 0;
                this.color = 0;
                return true;
            }
            if (this.digits < 0) return true;

            int digit = codePoint < 128 ? Character.digit(codePoint, 16) : -1;
            if (digit < 0) {
                this.digits = -1;
                return true;
            }

            this.color = this.color << 4 | digit;
            if (++this.digits < HEX_LENGTH) return true;
            this.digits = -1;
            return !isDark(this.color);
        }

        private static boolean isDark(int rgb) {
            int r = (rgb >> 16) & 0xFF;
            int g = (rgb >> 8) & 0xFF;
            int b = rgb & 0xFF;

            double luminance = (0.299 * r + 0.587 * g + 0.114 * b) / 255.0;
            return luminance < DarkHexColorReadabilityOptions.GetLuminanceThreshold();
        }
    }
}
