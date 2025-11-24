package de.deinname.statsplugin.mining;

import java.util.Locale;
import java.util.Map;

public final class MiningFormulaEvaluator {
    public double evaluate(String formula, Map<String, Double> variables) {
        Parser parser = new Parser(formula, variables);
        double value = parser.expression();
        parser.skipWhitespace();
        if (!parser.done() || !Double.isFinite(value)) {
            throw new IllegalArgumentException("Invalid formula near position " + parser.position());
        }
        return value;
    }

    private static final class Parser {
        private final String input;
        private final Map<String, Double> variables;
        private int position;

        private Parser(String input, Map<String, Double> variables) {
            this.input = input == null ? "" : input;
            this.variables = variables;
        }

        private double expression() {
            double value = term();
            while (true) {
                skipWhitespace();
                if (take('+')) value += term();
                else if (take('-')) value -= term();
                else return value;
            }
        }

        private double term() {
            double value = unary();
            while (true) {
                skipWhitespace();
                if (take('*')) value *= unary();
                else if (take('/')) value /= unary();
                else return value;
            }
        }

        private double unary() {
            skipWhitespace();
            if (take('+')) return unary();
            if (take('-')) return -unary();
            return primary();
        }

        private double primary() {
            skipWhitespace();
            if (take('(')) {
                double value = expression();
                require(')');
                return value;
            }
            if (position < input.length() && (Character.isDigit(input.charAt(position)) || input.charAt(position) == '.')) {
                return number();
            }
            String name = identifier();
            skipWhitespace();
            if (take('(')) return function(name);
            Double value = variables.get(name);
            if (value == null) value = variables.get(name.toLowerCase(Locale.ROOT));
            if (value == null) throw new IllegalArgumentException("Unknown variable " + name);
            return value;
        }

        private double function(String name) {
            double first = expression();
            if (name.equalsIgnoreCase("floor")) {
                require(')');
                return Math.floor(first);
            }
            if (name.equalsIgnoreCase("ceil")) {
                require(')');
                return Math.ceil(first);
            }
            require(',');
            double second = expression();
            if (name.equalsIgnoreCase("min")) {
                require(')');
                return Math.min(first, second);
            }
            if (name.equalsIgnoreCase("max")) {
                require(')');
                return Math.max(first, second);
            }
            if (name.equalsIgnoreCase("clamp")) {
                require(',');
                double third = expression();
                require(')');
                return Math.max(second, Math.min(third, first));
            }
            throw new IllegalArgumentException("Unknown function " + name);
        }

        private double number() {
            int start = position;
            while (position < input.length()
                    && (Character.isDigit(input.charAt(position)) || input.charAt(position) == '.')) position++;
            return Double.parseDouble(input.substring(start, position));
        }

        private String identifier() {
            int start = position;
            while (position < input.length()
                    && (Character.isLetterOrDigit(input.charAt(position)) || input.charAt(position) == '_')) position++;
            if (start == position) throw new IllegalArgumentException("Expected value at " + position);
            return input.substring(start, position);
        }

        private boolean take(char expected) {
            if (position < input.length() && input.charAt(position) == expected) {
                position++;
                return true;
            }
            return false;
        }

        private void require(char expected) {
            skipWhitespace();
            if (!take(expected)) throw new IllegalArgumentException("Expected " + expected + " at " + position);
        }

        private void skipWhitespace() {
            while (position < input.length() && Character.isWhitespace(input.charAt(position))) position++;
        }

        private boolean done() { return position >= input.length(); }
        private int position() { return position; }
    }
}
