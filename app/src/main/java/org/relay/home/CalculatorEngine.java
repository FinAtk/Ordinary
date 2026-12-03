package org.relay.home;
import java.math.BigDecimal;
import java.math.MathContext;
/** Bounded decimal expression evaluator. No evaluation of source code or external input. */
final class CalculatorEngine {
    private static final MathContext MC=MathContext.DECIMAL128;
    static String calculate(String expression){
        if(expression==null||expression.length()>160)throw new IllegalArgumentException("Expression too long");
        Parser p=new Parser(expression.replace('×','*').replace('÷','/').replace('−','-'));
        BigDecimal v=p.sum(0);p.space();
        if(p.i!=p.s.length())throw new IllegalArgumentException("Check the expression");
        return v.signum()==0?"0":v.stripTrailingZeros().toPlainString();
    }
    private static final class Parser{
        final String s;int i;Parser(String s){this.s=s;}
        void space(){while(i<s.length()&&Character.isWhitespace(s.charAt(i)))i++;}
        boolean take(char c){space();if(i<s.length()&&s.charAt(i)==c){i++;return true;}return false;}
        BigDecimal sum(int depth){BigDecimal v=product(depth);while(true){if(take('+'))v=v.add(product(depth),MC);else if(take('-'))v=v.subtract(product(depth),MC);else return v;}}
        BigDecimal product(int depth){BigDecimal v=atom(depth);while(true){if(take('*'))v=v.multiply(atom(depth),MC);else if(take('/')){BigDecimal d=atom(depth);if(d.signum()==0)throw new IllegalArgumentException("Cannot divide by zero");v=v.divide(d,MC);}else return v;}}
        BigDecimal atom(int depth){
            if(depth>24)throw new IllegalArgumentException("Expression too deeply nested");
            if(take('+'))return atom(depth+1);
            if(take('-'))return atom(depth+1).negate(MC);
            if(take('(')){BigDecimal v=sum(depth+1);if(!take(')'))throw new IllegalArgumentException("Missing closing bracket");return v;}
            space();int start=i;boolean dot=false;int digits=0;
            while(i<s.length()){char c=s.charAt(i);if(c>='0'&&c<='9'){digits++;i++;}else if(c=='.'&&!dot){dot=true;i++;}else break;}
            if(digits==0)throw new IllegalArgumentException("Enter a number");
            if(digits>34)throw new IllegalArgumentException("Use up to 34 digits per number");
            return new BigDecimal(s.substring(start,i),MC);
        }
    }
}
