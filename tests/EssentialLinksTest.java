package org.relay.home;
public class EssentialLinksTest {
    public static void main(String[] args){
        String[] ok={"https://facetime.apple.com/join#v=1&p=example", " https://facetime.apple.com/join?x=1 ","https://FACETIME.APPLE.COM/join"};
        String[] bad={null,"","http://facetime.apple.com/join","https://facetime.apple.com.evil.test/join","https://evil.test@facetime.apple.com/join","https://facetime.apple.com@evil.test/join","https://facetime.apple.com:444/join","https://facetime.apple.com/","javascript:alert(1)","https://facetime.apple.com/join bad","//facetime.apple.com/join","https://facetime.apple.com/"+"x".repeat(4097)};
        for(String v:ok)if(!v.trim().equals(EssentialLinks.faceTime(v)))throw new AssertionError("valid link rejected");
        for(String v:bad)if(EssentialLinks.faceTime(v)!=null)throw new AssertionError("invalid link accepted");
        System.out.println("EssentialLinks: "+(ok.length+bad.length)+" checks passed");
    }
}
