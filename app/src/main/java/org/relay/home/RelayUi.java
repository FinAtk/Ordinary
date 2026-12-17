package org.relay.home;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.view.View;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Button;
/** Reusable native UI primitives for RELAY-owned screens; no cross-app theming. */
final class RelayUi {
    static int dp(Context c,float n){return Math.round(n*c.getResources().getDisplayMetrics().density);}
    static GradientDrawable surface(Context c,int color){GradientDrawable d=new GradientDrawable();d.setColor(color);d.setCornerRadius(dp(c,RelayDesign.RADIUS));return d;}
    static void action(View v,String name){v.setMinimumHeight(dp(v.getContext(),RelayDesign.TOUCH));v.setFocusable(true);v.setSoundEffectsEnabled(false);v.setBackground(actionBackground(v.getContext()));if(name!=null)v.setContentDescription(name);v.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());}});}
    /** A persistent focus outline, not just a transient touch ripple. */
    private static RippleDrawable actionBackground(Context c){
        android.graphics.drawable.StateListDrawable states=new android.graphics.drawable.StateListDrawable();
        GradientDrawable focused=surface(c,Color.TRANSPARENT);
        focused.setStroke(dp(c,2),RelayDesign.ACCENT);
        states.addState(new int[]{android.R.attr.state_focused},focused);
        states.addState(new int[]{},new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
        return new RippleDrawable(ColorStateList.valueOf(RelayDesign.RIPPLE),states,surface(c,Color.WHITE));
    }
    private static android.graphics.Bitmap grain;
    /** One small deterministic opaque tile; no asset decode or frame-by-frame noise. */
    static android.graphics.drawable.Drawable background(Context c,boolean textured){
        if(!textured)return new android.graphics.drawable.ColorDrawable(RelayDesign.BG);
        if(grain==null){
            int n=RelayDesign.GRAIN_TILE;int[] pixels=new int[n*n];java.util.Random random=new java.util.Random(9137L);
            for(int i=0;i<pixels.length;i++)pixels[i]=RelayDesign.grainColour(RelayDesign.BG,random.nextInt(2*RelayDesign.GRAIN+1)-RelayDesign.GRAIN);
            grain=android.graphics.Bitmap.createBitmap(pixels,n,n,android.graphics.Bitmap.Config.ARGB_8888);
            grain.setDensity(android.graphics.Bitmap.DENSITY_NONE);
        }
        android.graphics.drawable.BitmapDrawable d=new android.graphics.drawable.BitmapDrawable(c.getResources(),grain);
        d.setTileModeXY(android.graphics.Shader.TileMode.REPEAT,android.graphics.Shader.TileMode.REPEAT);
        d.setFilterBitmap(false);return d;
    }
    static void heading(android.widget.TextView t){t.setTypeface(android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL));t.setLetterSpacing(-.012f);}
    static void materialKey(View v,boolean primary){
        Context c=v.getContext();GradientDrawable face=new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,primary?new int[]{RelayDesign.ACCENT,RelayDesign.ACCENT}:new int[]{RelayDesign.KEY_TOP,RelayDesign.KEY_BOTTOM});
        face.setCornerRadius(dp(c,RelayDesign.RADIUS));face.setStroke(dp(c,1),primary?RelayDesign.ACCENT:RelayDesign.LINE);
        v.setBackground(new RippleDrawable(ColorStateList.valueOf(primary?0x33000000:RelayDesign.RIPPLE),face,surface(c,Color.WHITE)));
    }
    /** Short registration rule, decorative only. */
    static View datum(Context c){View v=new View(c);v.setBackgroundColor(RelayDesign.ACCENT);v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);return v;}
    private RelayUi(){}
}
