package org.relay.home;
import android.content.*;
import android.text.InputFilter;
import android.text.InputType;
import android.view.Gravity;
import android.widget.*;
/** Native, offline calculator. Expressions are not written to persistent storage. */
final class CalculatorScreen {
    static void show(Context c,LinearLayout parent,float scale){
        EditText input=new EditText(c);
        input.setSingleLine(true);input.setInputType(InputType.TYPE_CLASS_TEXT|InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        input.setShowSoftInputOnFocus(false);input.setSelectAllOnFocus(false);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        input.setContentDescription("Calculation");input.setHint("0");input.setTextColor(RelayDesign.FG);input.setHintTextColor(RelayDesign.MUTED);input.setTextSize(27*scale);
        input.setBackground(RelayUi.surface(c,RelayDesign.SURFACE));input.setPadding(RelayUi.dp(c,12),RelayUi.dp(c,12),RelayUi.dp(c,12),RelayUi.dp(c,12));
        parent.addView(input,new LinearLayout.LayoutParams(-1,-2));
        TextView result=new TextView(c);result.setTextColor(RelayDesign.FG);result.setTextSize(30*scale);result.setFontFeatureSettings("tnum");result.setGravity(Gravity.END);result.setAccessibilityLiveRegion(android.view.View.ACCESSIBILITY_LIVE_REGION_POLITE);result.setPadding(0,RelayUi.dp(c,12),0,RelayUi.dp(c,16));parent.addView(result);
        String[][] keys={{"C","(",")","⌫"},{"7","8","9","÷"},{"4","5","6","×"},{"1","2","3","−"},{"0",".","+","="}};
        for(String[] line:keys){LinearLayout row=new LinearLayout(c);row.setOrientation(LinearLayout.HORIZONTAL);for(String key:line){
            TextView b=new TextView(c);b.setText(key);b.setGravity(Gravity.CENTER);b.setTextSize(22*scale);b.setTextColor(key.equals("=")?RelayDesign.BG:RelayDesign.FG);b.setFontFeatureSettings("tnum");
            RelayUi.action(b,key.equals("⌫")?"Delete":key.equals("C")?"Clear":key.equals("=")?"Equals":key);
            RelayUi.materialKey(b,key.equals("="));LinearLayout.LayoutParams keyParams=new LinearLayout.LayoutParams(0,RelayUi.dp(c,58),1);int margin=RelayUi.dp(c,3);keyParams.setMargins(margin,margin,margin,margin);row.addView(b,keyParams);
            b.setOnClickListener(v->{int start=Math.max(0,input.getSelectionStart()),end=Math.max(0,input.getSelectionEnd());int lo=Math.min(start,end),hi=Math.max(start,end);
                if(key.equals("=")){try{String answer=CalculatorEngine.calculate(input.getText().toString());result.setText(answer);if(answer.length()<=160){input.setText(answer);input.setSelection(input.length());}}catch(IllegalArgumentException|ArithmeticException e){result.setText(e.getMessage()==null?"Cannot calculate":e.getMessage());}return;}
                result.setText("");
                if(key.equals("C")){input.setText("");return;}
                if(key.equals("⌫")){if(lo!=hi)input.getText().delete(lo,hi);else if(lo>0)input.getText().delete(lo-1,lo);return;}
                input.getText().replace(lo,hi,key);
            });
        }parent.addView(row,new LinearLayout.LayoutParams(-1,-2));}
        TextView copy=new TextView(c);copy.setText("Copy result");copy.setTextColor(RelayDesign.MUTED);copy.setTextSize(16*scale);copy.setGravity(Gravity.CENTER_VERTICAL);RelayUi.action(copy,"Copy calculated result");parent.addView(copy,new LinearLayout.LayoutParams(-1,-2));
        copy.setOnClickListener(v->{try{String value=CalculatorEngine.calculate(input.getText().toString());ClipboardManager cm=c.getSystemService(ClipboardManager.class);if(cm!=null){cm.setPrimaryClip(ClipData.newPlainText("Calculation",value));result.setText(value);}}catch(IllegalArgumentException|ArithmeticException e){result.setText("Calculate a valid expression first.");}});
    }
}
