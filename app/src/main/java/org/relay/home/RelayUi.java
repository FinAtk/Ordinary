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
    static void action(View v,String name){v.setMinimumHeight(dp(v.getContext(),RelayDesign.TOUCH));v.setFocusable(true);v.setSoundEffectsEnabled(false);v.setBackground(new RippleDrawable(ColorStateList.valueOf(RelayDesign.RIPPLE),null,surface(v.getContext(),Color.WHITE)));if(name!=null)v.setContentDescription(name);v.setAccessibilityDelegate(new View.AccessibilityDelegate(){@Override public void onInitializeAccessibilityNodeInfo(View host,AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(host,info);info.setClassName(Button.class.getName());}});}
    private RelayUi(){}
}
