package org.relay.home;
public class CalculatorEngineTest {
    static int count;
    static void eq(String in,String out){String actual=CalculatorEngine.calculate(in);if(!actual.equals(out))throw new AssertionError(in+" = "+actual);count++;}
    static void bad(String in){try{CalculatorEngine.calculate(in);throw new AssertionError("Accepted "+in);}catch(IllegalArgumentException expected){count++;}}
    public static void main(String[] args){
        eq("0.1+0.2","0.3");eq("2+3×4","14");eq("(2+3)×4","20");eq("8÷4÷2","1");eq("−2×-3","6");eq("  .5 + 1.5 ","2");eq("1-1","0");eq("1/8","0.125");eq("2+-3","-1");eq("1/3","0.3333333333333333333333333333333333");
        bad("");bad("2/0");bad("1+");bad("(2+3");bad("2(3)");bad("1..2");bad("1e4");bad("1;exit");bad("9".repeat(35));bad("(".repeat(26)+"1"+")".repeat(26));bad("1".repeat(161));
        System.out.println("Calculator checks: "+count);
    }
}
