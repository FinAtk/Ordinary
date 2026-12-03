package org.relay.home;
/** Shared, dependency-free design tokens. Colours are opaque sRGB. */
final class RelayDesign {
    static final int BG=0xff191b19, FG=0xffe8e8df, MUTED=0xffa3a79d,
        LINE=0xff373c35, ACCENT=0xffb7c3ac, SURFACE=0xff242724,
        ATTENTION=0xffd2ae79, RIPPLE=0x22b7c3ac;
    static final int TOUCH=52, FIELD=52, RADIUS=12, MARGIN=24, TITLE=30, BODY=17, ROW=20, CAPTION=13;
    static final int GRAIN=3, GRAIN_TILE=96, KEY_TOP=0xff2b302a, KEY_BOTTOM=0xff242724;
    static int grainColour(int base,int amount){int d=Math.max(-GRAIN,Math.min(GRAIN,amount));int r=Math.max(0,Math.min(255,((base>>16)&255)+d));int g=Math.max(0,Math.min(255,((base>>8)&255)+d));int b=Math.max(0,Math.min(255,(base&255)+d));return 0xff000000|(r<<16)|(g<<8)|b;}
    private static double channel(int c) { double n=c/255.0; return n<=0.04045?n/12.92:Math.pow((n+0.055)/1.055,2.4); }
    static double luminance(int c){return .2126*channel((c>>16)&255)+.7152*channel((c>>8)&255)+.0722*channel(c&255);}
    static double contrast(int a,int b){double x=luminance(a),y=luminance(b);return (Math.max(x,y)+.05)/(Math.min(x,y)+.05);}
    private RelayDesign(){}
}
