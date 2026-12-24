package com.otryno.aether.core;

/**
 * Safe recursive-descent arithmetic parser (+, -, *, /, parentheses, decimals).
 */
public class SafeMathEvaluator {

    public static Double tryEvaluate(String raw) {
        if (raw == null) return null;
        String expr = raw.replaceAll("[^0-9+\\-*/().,]", "")
                .replace(',', '.')
                .trim();
        if (expr.isEmpty() || !expr.matches(".*[0-9].*")) {
            return null;
        }
        try {
            Parser p = new Parser(expr);
            double val = p.parse();
            if (Double.isNaN(val) || Double.isInfinite(val)) return null;
            return val;
        } catch (Exception e) {
            return null;
        }
    }

    private static class Parser {
        private final String s;
        private int pos = -1;
        private int ch;

        Parser(String s) {
            this.s = s;
        }

        void nextChar() {
            ch = (++pos < s.length()) ? s.charAt(pos) : -1;
        }

        boolean eat(int charToEat) {
            while (ch == ' ') nextChar();
            if (ch == charToEat) {
                nextChar();
                return true;
            }
            return false;
        }

        double parse() {
            nextChar();
            double x = parseExpression();
            if (pos < s.length()) {
                throw new RuntimeException("Carattere inatteso: " + (char) ch);
            }
            return x;
        }

        double parseExpression() {
            double x = parseTerm();
            for (; ; ) {
                if (eat('+')) x += parseTerm();
                else if (eat('-')) x -= parseTerm();
                else return x;
            }
        }

        double parseTerm() {
            double x = parseFactor();
            for (; ; ) {
                if (eat('*')) x *= parseFactor();
                else if (eat('/')) {
                    double d = parseFactor();
                    if (d == 0) throw new ArithmeticException("Divisione per zero");
                    x /= d;
                } else return x;
            }
        }

        double parseFactor() {
            if (eat('+')) return parseFactor();
            if (eat('-')) return -parseFactor();
            double x;
            int startPos = this.pos;
            if (eat('(')) {
                x = parseExpression();
                if (!eat(')')) throw new RuntimeException("Parentesi mancante");
            } else if ((ch >= '0' && ch <= '9') || ch == '.') {
                while ((ch >= '0' && ch <= '9') || ch == '.') nextChar();
                x = Double.parseDouble(s.substring(startPos, this.pos));
            } else {
                throw new RuntimeException("Token non valido");
            }
            return x;
        }
    }
}
