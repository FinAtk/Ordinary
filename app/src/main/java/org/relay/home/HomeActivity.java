package org.relay.home;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.role.RoleManager;
import android.content.*;
import android.content.pm.ResolveInfo;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Typeface;
import android.net.Uri;
import android.os.*;
import android.provider.*;
import android.text.*;
import android.view.*;
import android.widget.*;
import org.json.*;
import java.util.*;

public class HomeActivity extends Activity {
    private static final int BG=RelayDesign.BG, FG=RelayDesign.FG, MUTED=RelayDesign.MUTED, LINE=RelayDesign.LINE, ACCENT=RelayDesign.ACCENT, SURFACE=RelayDesign.SURFACE;
    private static final int PICK_FILE=21, HOME_ROLE=22, IMPORT_FILES=23, IMPORT_PASSES=24, EXPORT_FILE=25, EXPORT_ORGANISER=26, RESTORE_ORGANISER=27;
    private String exportId="";
    private SensoryPreview sensory;
    private TextView connectionStatus;
    private TextView messageDot;
    private final Runnable indicatorChanged=()->runOnUiThread(this::refreshMessageDot);
    private void refreshMessageDot(){if(messageDot!=null){boolean active=prefs.getBoolean("message_indicator",false)&&MessageObserver.state==1;messageDot.setVisibility(active?View.VISIBLE:View.INVISIBLE);View parent=(View)messageDot.getParent();if(parent!=null)parent.setContentDescription(active?"Messages, active message notifications":"Messages");}}
    private void messageHomeRow(){LinearLayout row= new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);row.setMinimumHeight(dp(RelayDesign.TOUCH));row.setPadding(dp(8),dp(10),dp(8),dp(10));TextView title=text("Messages",20,FG);title.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(title,new LinearLayout.LayoutParams(0,-2,1));messageDot=text("•",20,ACCENT);messageDot.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.addView(messageDot,new LinearLayout.LayoutParams(dp(16),-2));RelayUi.action(row,"Messages");row.setOnClickListener(v->messages());content.addView(row);refreshMessageDot();}
    private void openCamera(){open("Camera",()->{if(!launch(new Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA)))chooseApp("Camera");});}
    private void camera(){base("Camera");action(content,"Take a photograph","Open the device or selected camera",this::openCamera);action(content,"Record video","Open the device video camera",()->{if(!launch(new Intent(MediaStore.INTENT_ACTION_VIDEO_CAMERA)))toast("No compatible video camera. Try your selected camera app.");});action(content,"Choose camera application",null,()->chooseApp("Camera"));action(content,"Files & camera storage","Select and import existing photographs or videos",this::files);label(content,"Your camera application manages capture and storage. Ordinary does not access the camera or automatically import media.",13,MUTED);}
    private void calculator(){base("Calculator");CalculatorScreen.show(this,content,scale);action(content,"Other calculator",null,()->open("Calculator",()->chooseApp("Calculator")));}
    private final StopwatchState stopwatch=new StopwatchState();
    private void openClock(){base("Clock");ClockScreen.show(this,content,scale,stopwatch);label(content,"Stopwatch runs during this application session; process restart resets it.",13,MUTED);action(content,"Alarms","Managed by Android",()->{if(!launch(new Intent(AlarmClock.ACTION_SHOW_ALARMS)))chooseApp("Clock");});action(content,"Timers","Open device timers",()->{if(!launch(new Intent(AlarmClock.ACTION_SHOW_TIMERS)))chooseApp("Clock");});}
    private static final int REMINDER_ACCESS=35;
    private void reminderAccess(){
        if(prefs.getBoolean(ReminderAlerts.ENABLED,false)){
            prefs.edit().putBoolean(ReminderAlerts.ENABLED,false).commit();ReminderAlerts.reconcile(this,false);reminders();return;
        }
        new AlertDialog.Builder(this).setTitle("Enable reminder alerts?").setMessage("Ordinary can post private alerts for local reminders and explicitly enabled local events. Approximate timing is the default; Android notification and quiet settings remain in control. Alerts can be delayed.").setNegativeButton("Not now",null).setPositiveButton("Enable",(d,w)->{
            prefs.edit().putBoolean(ReminderAlerts.ENABLED,true).commit();ReminderAlerts.channel(this);
            if(Build.VERSION.SDK_INT>=33&&checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS)!=android.content.pm.PackageManager.PERMISSION_GRANTED)requestPermissions(new String[]{android.Manifest.permission.POST_NOTIFICATIONS},REMINDER_ACCESS);
            else{ReminderAlerts.reconcile(this,false);reminders();}
        }).show();
    }
    private void reminderPrecision(){
        if(prefs.getBoolean(ReminderAlerts.PRECISE,false)){
            prefs.edit().putBoolean(ReminderAlerts.PRECISE,false).commit();ReminderAlerts.reconcile(this,true);reminders();return;
        }
        new AlertDialog.Builder(this).setTitle("Request precise reminder timing?")
            .setMessage("Precise local alerts may use more battery. Android can still delay or block them. If special access is unavailable, Ordinary uses approximate timing. Native calendar alerts are managed separately.")
            .setNegativeButton("Not now",null).setPositiveButton("Use precise timing",(d,w)->{
                if(!prefs.edit().putBoolean(ReminderAlerts.PRECISE,true).commit()){toast("Preference not saved.");return;}
                ReminderAlerts.reconcile(this,true);reminders();
                if(!ReminderAlerts.exactAllowed(this))openExactAlarmSettings();
            }).show();
    }
    private void openExactAlarmSettings(){
        if(Build.VERSION.SDK_INT>=31){
            Intent i=new Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,Uri.parse("package:"+getPackageName()));
            if(!launch(i))toast("Exact alarm settings unavailable. Approximate alerts remain available.");
        }
    }
    private void openDeviceEvent(long id,long start,long end){Intent i=new Intent(Intent.ACTION_VIEW,ContentUris.withAppendedId(CalendarContract.Events.CONTENT_URI,id)).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME,end);if(!launch(i))toast("No calendar application can open this event.");}
    private boolean calendarGranted(){return checkSelfPermission(android.Manifest.permission.READ_CALENDAR)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    private static final int CALENDAR_ACCESS=31, PICK_CONTACT=32, CONTACT_ACCESS=33, PICK_CALL_CONTACT=34;
    private EditText personName,personNumber;
    private void pickContact(){try{startActivityForResult(new Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE),PICK_CONTACT);}catch(ActivityNotFoundException|SecurityException e){toast("No contact picker available. Enter the details manually.");}}
    private void acceptContact(Uri uri){if(!page.equals("Add person")||personName==null||personNumber==null||uri==null||!"content".equals(uri.getScheme())||!ContactsContract.AUTHORITY.equals(uri.getAuthority()))return;try(Cursor c=getContentResolver().query(uri,new String[]{ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){if(c==null||!c.moveToFirst())throw new IllegalStateException();personName.setText(c.getString(0));personNumber.setText(c.getString(1));toast("Review the selected contact before saving.");}catch(Exception e){toast("Contact unavailable. Enter the details manually.");}}
    private void calendarAccess(){if(calendarGranted()){boolean enabled=!prefs.getBoolean("device_agenda",false);prefs.edit().putBoolean("device_agenda",enabled).apply();render(page);return;}new AlertDialog.Builder(this).setTitle("Show device calendar?").setMessage("Ordinary reads visible calendar occurrences only when you open Today or Calendar. It does not modify or synchronise your calendar, and does not retain a copy.").setNegativeButton("Not now",null).setPositiveButton("Continue",(d,w)->requestPermissions(new String[]{android.Manifest.permission.READ_CALENDAR},CALENDAR_ACCESS)).show();}
    @Override public void onRequestPermissionsResult(int code,String[] permissions,int[] results){super.onRequestPermissionsResult(code,permissions,results);if(code==REMINDER_ACCESS){ReminderAlerts.reconcile(this,false);if(page.equals("Reminders"))reminders();return;}if(code==CONTACT_ACCESS){if(page.equals("Device people"))devicePeople();return;}if(code==CALENDAR_ACCESS){boolean granted=calendarGranted();prefs.edit().putBoolean("device_agenda",granted).apply();if(page.equals("Today")||page.equals("Calendar")||page.equals("Settings"))render(page);if(!granted)toast("Calendar access not granted. Local events remain available.");}}
    private final java.util.concurrent.ExecutorService providerWorker=java.util.concurrent.Executors.newSingleThreadExecutor();
    @Override protected void onDestroy(){providerWorker.shutdownNow();super.onDestroy();}
    private ScrollView currentScroll;
    private final LinkedHashMap<String,Integer> scrollPositions=new LinkedHashMap<>();
    private void rememberScroll(){if(currentScroll==null)return;scrollPositions.put(page,currentScroll.getScrollY());while(scrollPositions.size()>64)scrollPositions.remove(scrollPositions.keySet().iterator().next());}
    private void refreshConnection(){if(connectionStatus!=null&&page.equals("Connectivity")){ConnectionSnapshot v=ConnectionSnapshot.read(this);connectionStatus.setText(v.transport+"\n"+v.status+"\n"+v.metering);}}
    
    private final Handler importHandler=new Handler(Looper.getMainLooper());
    private TextView importStatus;
    private boolean wasImporting;
    private final Runnable watchImports=new Runnable(){public void run(){boolean active=ImportSession.running;if(importStatus!=null&&(page.equals("Files")||page.equals("Passes"))){if(active){importStatus.setText(ImportSession.completed+" / "+ImportSession.total+" available locally\n"+ImportSession.phase+" · "+ImportSession.current+"\n"+android.text.format.Formatter.formatFileSize(HomeActivity.this,ImportSession.bytes)+" read");}else if(wasImporting){refreshLibrary();}else if(ExportSession.running){importStatus.setText("Exporting a copy…");}else if(!ExportSession.result.isEmpty()){importStatus.setText(ExportSession.result);}}wasImporting=active;if((active||ExportSession.running)&&importStatus!=null)importHandler.postDelayed(this,400);}};
    @Override protected void onResume(){super.onResume();ReminderAlerts.reconcile(this,false);MessageObserver.changed=indicatorChanged;MessageObserver.refreshIfConnected();refreshMessageDot();refreshConnection();if(page.equals("Today"))today();else if(page.equals("Calendar"))calendar();else if(page.equals("Home controls"))domestic();else if(page.equals("Reminders"))reminders();if(page.equals("Device people")&&!contactsGranted())devicePeople();importHandler.removeCallbacks(watchImports);importHandler.post(watchImports);}
    @Override protected void onPause(){if(MessageObserver.changed==indicatorChanged)MessageObserver.changed=null;importHandler.removeCallbacks(watchImports);flushDrafts(true);if(sensory!=null)sensory.stop();super.onPause();}
    private void exportCopy(Uri destination){if(ExportSession.start(this,exportId,destination)){if(importStatus!=null)importStatus.setText("Exporting a copy. The saved original is unchanged.");else toast("Export started. See Files or Passes for the result.");}else toast("An export is already in progress or the file is unavailable.");exportId="";if(importStatus!=null){importHandler.removeCallbacks(watchImports);importHandler.post(watchImports);}}
    private void refreshLibrary(){if(page.equals("Passes"))passes();else if(page.equals("Files"))files();}
    private android.content.SharedPreferences prefs;
    private LinearLayout root, content;
    private String page="Home";
    private final ArrayDeque<String> history=new ArrayDeque<>();
    private boolean restoring=false;
    private TextView status;
    private String mapDraft="";
    private int mapMode=2;
    private String findQuery="";
    private String directoryQuery="";
    private String directoryPage="";
    private java.time.LocalDate calendarDate=java.time.LocalDate.now();
    private void resetHome(){history.clear();scrollPositions.clear();currentScroll=null;findQuery="";directoryQuery="";directoryPage="";restoring=true;try{showHome();}finally{restoring=false;}}
    private void render(String name){
        NavigationRoute route=NavigationRoute.parse(name);
        switch(route.kind){
            case HOME: showHome(); break;
            case PHONE: phone(); break;
            case DIAL: dial(); break;
            case DEVICE_PEOPLE: devicePeople(); break;
            case MESSAGES: messages(); break;
            case MAIL: mail(); break;
            case CAPTURE: capture(); break;
            case ADD_PERSON: newPerson(); break;
            case MAPS: maps(); break;
            case NOTES: notes(); break;
            case ORGANISER: organiserHub(); break;
            case SHOPPING: shopping(); break;
            case REMINDERS: reminders(); break;
            case TODAY: today(); break;
            case FIND: find(); break;
            case CALENDAR: calendar(); break;
            case CONNECTIVITY: connectivity(); break;
            case TOOLS: tools(); break;
            case DELIVERIES: deliveries(); break;
            case FILES: files(); break;
            case PASSES: passes(); break;
            case SETTINGS: relaySettings(); break;
            case SOUND_ATTENTION: sensorySettings(); break;
            case SOUND_PREVIEWS: soundPreviews(); break;
            case APPLICATIONS: directory(null); break;
            case HOME_LAYOUT: homeLayout(); break;
            case FACETIME: faceTime(); break;
            case TRAVEL: travel(); break;
            case HOME_CONTROLS: domestic(); break;
            case CAMERA: camera(); break;
            case CLOCK: openClock(); break;
            case CALCULATOR: calculator(); break;
            case PERSON: person(route.argument); break;
            case COMPOSE: compose(route.argument,route.protocol); break;
            case CHOOSE: directory(route.argument); break;
            case UNKNOWN: showHome(); break;
        }
    }
    private void goBack(){if(history.isEmpty()){resetHome();return;}String target=history.removeLast();restoring=true;try{render(target);}finally{restoring=false;}}
    @Override protected void onSaveInstanceState(Bundle out){super.onSaveInstanceState(out);rememberScroll();Bundle positions=new Bundle();for(Map.Entry<String,Integer> e:scrollPositions.entrySet())positions.putInt(e.getKey(),e.getValue());out.putBundle("scroll",positions);out.putString("page",page);out.putString("exportId",exportId);out.putStringArrayList("history",new ArrayList<>(history));out.putString("mapDraft",mapDraft);out.putString("dialDraft",dialDraft);out.putInt("mapMode",mapMode);out.putString("findQuery",findQuery);out.putString("directoryQuery",directoryQuery);out.putString("directoryPage",directoryPage);out.putString("calendarDate",calendarDate.toString());}

    private float scale=1;
    private int dp(float n){return Math.round(n*getResources().getDisplayMetrics().density);}
    @Override public void onCreate(Bundle state){super.onCreate(state); if(Build.VERSION.SDK_INT>=33)setRecentsScreenshotEnabled(false); prefs=getSharedPreferences("relay",MODE_PRIVATE); scale=prefs.getBoolean("large",false)?1.15f:1f; getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE); if(Build.VERSION.SDK_INT>=30)getWindow().setDecorFitsSystemWindows(false); if(state!=null){Bundle positions=state.getBundle("scroll");if(positions!=null)for(String k:positions.keySet())scrollPositions.put(k,positions.getInt(k));exportId=state.getString("exportId","");ArrayList<String> h=state.getStringArrayList("history");if(h!=null)history.addAll(h);mapDraft=state.getString("mapDraft","");dialDraft=state.getString("dialDraft","");mapMode=state.getInt("mapMode",2);findQuery=state.getString("findQuery","");directoryQuery=state.getString("directoryQuery","");directoryPage=state.getString("directoryPage","");try{calendarDate=java.time.LocalDate.parse(state.getString("calendarDate",""));}catch(Exception ignored){calendarDate=java.time.LocalDate.now();}restoring=true;try{render(state.getString("page","Home"));}finally{restoring=false;}}else {showHome();receiveSharedText(getIntent());}}
    @Override protected void onNewIntent(Intent i){super.onNewIntent(i);if(Intent.ACTION_SEND.equals(i.getAction())){receiveSharedText(i);return;}setIntent(i);if(Intent.ACTION_MAIN.equals(i.getAction()))resetHome();}
    private AlertDialog shareReview;
    private void receiveSharedText(Intent intent){
        if(intent==null||!Intent.ACTION_SEND.equals(intent.getAction()))return;
        setIntent(new Intent(Intent.ACTION_MAIN));
        if(shareReview!=null){shareReview.dismiss();shareReview=null;}
        final String incoming;
        try{incoming=MailCapture.sharedText(intent.getType(),intent.getCharSequenceExtra(Intent.EXTRA_TEXT));}
        catch(RuntimeException e){toast("Only non-empty shared text up to 50,000 characters is supported.");return;}
        String existing=prefs.getString("capture.source","");
        boolean replace=!existing.isEmpty()&&!existing.equals(incoming);
        String preview=incoming.length()>400?incoming.substring(0,400)+"… (preview)":incoming;
        shareReview=new AlertDialog.Builder(this).setTitle("Capture shared text?")
            .setMessage((replace?"Replace the current captured text? Saved entries and review drafts are unchanged.\n\n":"Review the text before keeping it.\n\n")+preview)
            .setNegativeButton("Cancel",null)
            .setPositiveButton(replace?"Replace and review":"Review",(d,w)->{
                if(!prefs.edit().putString("capture.source",incoming).commit()){toast("Could not save shared text.");return;}
                capture();
            }).create();
        protectReview(shareReview);shareReview.show();
    }
    @Override public void onBackPressed(){if(!page.equals("Home"))goBack();else if(!isTaskRoot())super.onBackPressed();}
    private TextView text(String s,float size,int colour){TextView t=new TextView(this);t.setText(s);t.setTextSize(size*scale);t.setTextColor(colour);t.setGravity(Gravity.CENTER_VERTICAL);t.setFontFeatureSettings("tnum");return t;}
    private LinearLayout column(){LinearLayout l=new LinearLayout(this);l.setOrientation(LinearLayout.VERTICAL);return l;}
    private void base(String title){if(sensory!=null)sensory.stop();rememberScroll();connectionStatus=null;messageDot=null;personName=null;personNumber=null;boolean restoreScroll=restoring||page.equals(title);boolean draftSaved=flushDrafts(false);if(!restoring&&!page.equals(title))history.addLast(page);page=title;applyDisplayPrivacy(title);importHandler.removeCallbacks(watchImports);importStatus=null;root=column();root.setBackground(RelayUi.background(this,prefs.getBoolean("material.texture",true)));setContentView(root);root.setOnApplyWindowInsetsListener((v,in)->{if(Build.VERSION.SDK_INT>=30){android.graphics.Insets a=in.getInsets(WindowInsets.Type.systemBars()|WindowInsets.Type.displayCutout()|WindowInsets.Type.ime());v.setPadding(a.left,a.top,a.right,a.bottom);}else{v.setPadding(0,0,0,0);}return in;});root.requestApplyInsets();ScrollView sc=new ScrollView(this);currentScroll=sc;sc.setFillViewport(true);root.addView(sc,new LinearLayout.LayoutParams(-1,0,1));content=column();content.setPadding(dp(RelayDesign.MARGIN),dp(20),dp(RelayDesign.MARGIN),dp(20));content.setFocusableInTouchMode(true);sc.addView(content,new ScrollView.LayoutParams(-1,-2));content.requestFocus();status=text("",15,FG);status.setPadding(dp(24),dp(12),dp(24),dp(12));status.setBackgroundColor(SURFACE);status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);status.setVisibility(View.GONE);root.addView(status,new LinearLayout.LayoutParams(-1,-2));if(!title.equals("Home")){action(content,"Back",history.isEmpty()?"Home":history.peekLast().startsWith("Person ")?"Correspondence":history.peekLast().startsWith("Compose ")?"Message":history.peekLast(),this::goBack);TextView heading=text(title.startsWith("Person ")?"Correspondence":title.startsWith("Compose ")?"Message":title,RelayDesign.TITLE,FG);RelayUi.heading(heading);androidx.core.view.ViewCompat.setAccessibilityHeading(heading,true);heading.setPadding(0,dp(8),0,dp(8));content.addView(heading);content.addView(RelayUi.datum(this),new LinearLayout.LayoutParams(dp(28),dp(1)));gap(content,11);}if(restoreScroll){final int y=scrollPositions.getOrDefault(title,0);sc.post(()->{if(currentScroll==sc)sc.scrollTo(0,y);});}if(!draftSaved)toast("Some draft changes could not be saved. Keep Ordinary open and retry.");}
    private void label(LinearLayout parent,String s,float size,int c){TextView t=text(s,size,c);t.setPadding(0,dp(6),0,dp(6));parent.addView(t,new LinearLayout.LayoutParams(-1,-2));}
    private void rule(LinearLayout parent){View v=new View(this);v.setBackgroundColor(LINE);parent.addView(v,new LinearLayout.LayoutParams(-1,dp(1)));}
    private void gap(LinearLayout p,int h){p.addView(new View(this),new LinearLayout.LayoutParams(1,dp(h)));}
    private void action(LinearLayout p,String name,String sub,Runnable run){LinearLayout row=column();row.setGravity(Gravity.CENTER_VERTICAL);row.setPadding(dp(8),dp(10),dp(8),dp(10));RelayUi.action(row,sub==null?name:name+", "+sub);row.addView(text(name,RelayDesign.ROW,FG));if(sub!=null)row.addView(text(sub,RelayDesign.CAPTION,MUTED));for(int j=0;j<row.getChildCount();j++)row.getChildAt(j).setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);row.setOnClickListener(v->run.run());p.addView(row,new LinearLayout.LayoutParams(-1,-2));}
    private EditText field(LinearLayout p,String hint,String value,boolean multi){EditText e=new EditText(this);e.setId(View.generateViewId());TextView name=text(hint,RelayDesign.CAPTION,MUTED);name.setLabelFor(e.getId());name.setPadding(0,dp(12),0,dp(6));p.addView(name,new LinearLayout.LayoutParams(-1,-2));e.setTextColor(FG);e.setHintTextColor(MUTED);e.setTextSize(RelayDesign.BODY*scale);e.setMinimumHeight(dp(RelayDesign.FIELD));e.setText(value);e.setSingleLine(!multi);if(multi){e.setMinLines(4);e.setGravity(Gravity.TOP);e.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_MULTI_LINE|android.text.InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);}e.setBackground(RelayUi.surface(this,SURFACE));e.setPadding(dp(12),dp(12),dp(12),dp(12));e.setOnFocusChangeListener((v,focused)->{android.graphics.drawable.GradientDrawable d=RelayUi.surface(this,SURFACE);if(focused)d.setStroke(dp(2),ACCENT);e.setBackground(d);});e.setImeOptions(e.getImeOptions()|android.view.inputmethod.EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);p.addView(e,new LinearLayout.LayoutParams(-1,-2));return e;}
    /** Search filters locally; the IME action only dismisses the keyboard. */
    private EditText searchField(LinearLayout p,String hint,String value){
        EditText e=field(p,hint,value,false);
        literalInput(e);
        e.setImeOptions((e.getImeOptions()&~android.view.inputmethod.EditorInfo.IME_MASK_ACTION)|android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH);
        e.setOnEditorActionListener((v,action,event)->{
            if(action!=android.view.inputmethod.EditorInfo.IME_ACTION_SEARCH||event!=null)return false;
            android.view.inputmethod.InputMethodManager ime=getSystemService(android.view.inputmethod.InputMethodManager.class);
            if(ime!=null)ime.hideSoftInputFromWindow(e.getWindowToken(),0);
            return true;
        });
        return e;
    }
    /** Preserve literal identifiers; native IMEs retain control of text composition. */
    private void literalInput(EditText e){e.setRawInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);}
    private boolean privateDisplay(){
        try{return prefs.getBoolean("privacy.protected_display",false);}catch(RuntimeException invalid){return true;}
    }
    /** Opt-in protection for selected Ordinary-owned screens, not other applications. */
    private void applyDisplayPrivacy(String title){
        boolean sensitive=title.equals("Phone")||title.equals("Messages")||title.equals("Dial")||title.equals("Device people")||title.equals("Add person")||title.equals("FaceTime")||title.equals("Capture")||title.startsWith("Person ")||title.startsWith("Compose ");
        if(privateDisplay()&&sensitive)getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
        else getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    private void protectReview(AlertDialog dialog){
        if(privateDisplay()&&dialog.getWindow()!=null)dialog.getWindow().addFlags(WindowManager.LayoutParams.FLAG_SECURE);
    }
    /** Explicit copy only; flag previews, not a confidentiality guarantee. */
    private void copyPrivateReference(String value){
        try{
            android.content.ClipboardManager cm=getSystemService(android.content.ClipboardManager.class);
            if(cm==null)throw new IllegalStateException();
            ClipData clip=ClipData.newPlainText("Tracking number",value);
            android.os.PersistableBundle extras=new android.os.PersistableBundle();
            extras.putBoolean("android.content.extra.IS_SENSITIVE",true);
            clip.getDescription().setExtras(extras);
            cm.setPrimaryClip(clip);
            if(Build.VERSION.SDK_INT<33)toast("Tracking number copied.");
        }catch(RuntimeException ex){toast("Could not copy tracking number.");}
    }
    /** Optional confirmation only after a successful local write. */
    private void confirmLocalSave(){
        try{
            if(Build.VERSION.SDK_INT>=30&&root!=null&&prefs.getBoolean("feedback.local.confirm",false)&&attentionMode()==AttentionPolicy.Mode.EVERYDAY)
                root.performHapticFeedback(android.view.HapticFeedbackConstants.CONFIRM);
        }catch(RuntimeException ignored){} // Feedback must not change the result of a successful write.
    }
    private void toast(String s){if(status!=null){status.setText(s);status.setVisibility(View.VISIBLE);}}
    private boolean launch(Intent i){try{startActivity(i);return true;}catch(ActivityNotFoundException|SecurityException e){return false;}}
    private boolean pkg(String p){Intent i=getPackageManager().getLaunchIntentForPackage(p);return i!=null&&launch(i);}
    private void open(String name,Runnable fallback,String... pkgs){String assigned=prefs.getString("slot."+name,"");if(!assigned.isEmpty()&&pkg(assigned))return;for(String p:pkgs)if(pkg(p))return;if(fallback!=null)fallback.run();else chooseApp(name);}
    /** Prefer native temporary settings panels; retain the existing settings fallback. */
    private void nativePanel(String panel,String fallback){
        if(Build.VERSION.SDK_INT>=29&&launch(new Intent(panel)))return;
        settings(fallback);
    }
    private void settings(String action){if(!launch(new Intent(action)))launch(new Intent(Settings.ACTION_SETTINGS));}
    private void showHome(){base("Home");content.addView(RelayUi.datum(this),new LinearLayout.LayoutParams(dp(28),dp(1)));gap(content,11);TextClock date=new TextClock(this);date.setFormat12Hour("EEEE, d MMMM");date.setFormat24Hour("EEEE, d MMMM");date.setTextColor(MUTED);date.setTextSize(15*scale);date.setMinimumHeight(dp(48));RelayUi.action(date,"Date, open calendar");date.setContentDescription(null);date.setOnClickListener(v->calendar());content.addView(date);TextClock clock=new TextClock(this);clock.setFormat12Hour("h:mm a");clock.setFormat24Hour("HH:mm");clock.setTextColor(FG);clock.setTextSize(56*scale);clock.setMaxLines(1);clock.setAutoSizeTextTypeUniformWithConfiguration(24,Math.round(56*scale),1,android.util.TypedValue.COMPLEX_UNIT_SP);clock.setTypeface(Typeface.create("sans-serif-light",Typeface.NORMAL));clock.setFontFeatureSettings("tnum");clock.setLetterSpacing(-.025f);clock.setMinimumHeight(dp(56));RelayUi.action(clock,null);clock.setOnClickListener(v->openClock());content.addView(clock);gap(content,16);
        for(String name:homeShortcuts())homeShortcut(name);
        gap(content,12);action(content,"Today","Agenda and outstanding items",this::today);action(content,"Find","Search saved information",this::find);action(content,"Applications","Browse applications in this profile",()->directory(null));action(content,"Tools","Utilities and settings",this::tools);
    }
    private List<String> homeShortcuts(){return HomeLayout.decode(prefs.getString("home.layout",null),prefs.getBoolean("camera.shortcut",false),prefs.getBoolean("domestic.shortcut",false));}
    private void saveHome(List<String> items){prefs.edit().putString("home.layout",HomeLayout.encode(items)).apply();}
    private void toggleHome(String name){List<String> items=homeShortcuts();if(items.contains(name))items.remove(name);else if(HomeLayout.ALLOWED.contains(name))items.add(name);saveHome(items);}
    private void homeShortcut(String name){
        if(!LauncherPresentation.secondary(name).isEmpty()){
            LinearLayout pair=new LinearLayout(this);pair.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout primary=column();pair.addView(primary,new LinearLayout.LayoutParams(0,-2,1));
            action(primary,name,null,()->render(name));
            TextView more=text("More",14,MUTED);more.setGravity(Gravity.CENTER);more.setPadding(dp(8),0,dp(8),0);
            more.setMinimumWidth(dp(52));RelayUi.action(more,"More "+name+" actions");
            more.setOnClickListener(v->secondaryActions(name));pair.addView(more,new LinearLayout.LayoutParams(-2,-2));
            content.addView(pair,new LinearLayout.LayoutParams(-1,-2));return;
        }
        switch(name){case "Messages":messageHomeRow();break;case "Wallet":action(content,name,null,this::passes);break;case "Camera":action(content,name,null,this::openCamera);break;case "Clock":action(content,name,null,this::openClock);break;case "Gallery":action(content,name,null,()->open("Gallery",()->chooseApp("Gallery")));break;case "Calculator":action(content,name,null,this::calculator);break;default:action(content,name,null,()->render(name));}}
    private void secondaryActions(String name){
        List<LauncherPresentation.Secondary> choices=LauncherPresentation.secondary(name);
        if(choices.isEmpty())return;
        String[] labels=new String[choices.size()];for(int i=0;i<labels.length;i++)labels[i]=choices.get(i).label;
        new AlertDialog.Builder(this).setTitle(name).setItems(labels,(d,w)->{
            switch(choices.get(w)){
                case DIAL: dial();break;
                case DEVICE_PEOPLE: phone();pickCallContact();break;
                case NATIVE_PHONE: nativePhone();break;
                case CAPTURE: capture();break;
                case REMINDERS: reminders();break;
                case SHOPPING: shopping();break;
                case MAPS: maps();break;
                case PASSES: passes();break;
                case RIDE: open("Uber",null,"com.ubercab");break;
            }
        }).setNegativeButton("Cancel",null).show();
    }
    private void homeLayout(){base("Home layout");label(content,"Choose and order your shortcuts. Today, Find, Applications and Tools always remain available.",15,MUTED);List<String> items=homeShortcuts();label(content,"On Home",17,MUTED);for(int i=0;i<items.size();i++){String name=items.get(i);final int index=i;action(content,name,"Position "+(i+1),()->{List<String> options=new ArrayList<>();if(index>0)options.add("Move up");if(index<items.size()-1)options.add("Move down");options.add("Remove from Home");new AlertDialog.Builder(this).setTitle(name).setItems(options.toArray(new String[0]),(d,w)->{String choice=options.get(w);List<String> current=homeShortcuts();if(choice.equals("Remove from Home"))current.remove(name);else HomeLayout.move(current,name,choice.equals("Move up")?-1:1);saveHome(current);homeLayout();}).setNegativeButton("Cancel",null).show();});}if(items.isEmpty())label(content,"No additional shortcuts.",14,MUTED);label(content,"Available shortcuts",17,MUTED);for(String name:HomeLayout.ALLOWED)if(!items.contains(name))action(content,name,"Add to Home",()->{toggleHome(name);homeLayout();});action(content,"Restore default layout",null,()->new AlertDialog.Builder(this).setTitle("Restore default home?").setMessage("Only shortcut order and visibility will change. Your data and app assignments remain.").setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{saveHome(HomeLayout.defaults(false,false));homeLayout();}).show());}
    private void mail(){base("Mail");
        action(content,"Inbox",null,()->open("Mail",()->chooseApp("Mail"),"net.thunderbird.android","com.fsck.k9","com.google.android.gm"));
        action(content,"Write email",null,()->{if(!launch(new Intent(Intent.ACTION_SENDTO,Uri.parse("mailto:"))))toast("No email application available. Choose one in Settings.");});
        gap(content,16);label(content,"Keep what you need",15,MUTED);
        action(content,"Capture text","Notes, appointments and tracking references",this::capture);
        action(content,"Tickets and passes","Import a saved attachment",this::passes);
        action(content,"Files","Import documents or photographs",this::files);
        label(content,"Mail stays in your chosen email application. Ordinary does not access your inbox or account credentials.",14,MUTED);
    }
    private void capture(){base("Capture");label(content,"Share or paste only the details you want to keep. Nothing is fetched or sent.",15,MUTED);
        EditText source=field(content,"Selected text",prefs.getString("capture.source",""),true);source.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MailCapture.MAX_TEXT)});bindDraft(source,"capture.source");
        gap(content,12);label(content,"Save to",15,MUTED);
        action(content,"Notes",null,()->captureReview(OrganiserStore.Kind.NOTE,source));
        action(content,"Calendar","Review title and date",()->captureReview(OrganiserStore.Kind.EVENT,source));
        action(content,"Reminders","Review title and time",()->captureReview(OrganiserStore.Kind.REMINDER,source));
        action(content,"Checklist","Create a local task",()->captureReview(OrganiserStore.Kind.TASK,source));
        action(content,"Shopping","Create a local list item",()->captureReview(OrganiserStore.Kind.SHOPPING,source));
        action(content,"Deliveries",null,()->captureReview(OrganiserStore.Kind.PARCEL,source));
        gap(content,16);action(content,"Clear captured text",null,()->new AlertDialog.Builder(this).setTitle("Clear captured text?").setMessage("Saved entries and unfinished review drafts remain unchanged.").setNegativeButton("Keep",null).setPositiveButton("Clear",(d,w)->{if(prefs.edit().putString("capture.source","").commit()){source.setText("");toast("Captured text cleared.");}else toast("Clear not confirmed. Retry before leaving.");}).show());
        label(content,"Captured text and review drafts are stored privately on this device, not separately encrypted. Clear them when no longer needed.",13,MUTED);
    }
    private void captureReview(OrganiserStore.Kind kind,EditText source){try{
        String key="capture.draft."+kind.name()+".";
        if(draftPresent(key)){new AlertDialog.Builder(this).setTitle("Continue unfinished review?").setMessage("There is an earlier review for this destination. You can finish it or discard it before starting another.").setNegativeButton("Keep for later",null).setPositiveButton("Continue",(d,w)->editor(kind,null,OrganiserStore.create(kind,"","","",kind==OrganiserStore.Kind.PARCEL?"OTHER":""))).show();return;}
        editor(kind,null,MailCapture.seed(kind,source.getText().toString()));
    }catch(IllegalArgumentException e){source.setError(e.getMessage());source.requestFocus();}}
    private void domestic(){base("Home controls");
        DomesticLinks.Provider preferred=DomesticLinks.preferred(prefs.getString("domestic.provider","google"));
        label(content,"Your existing smart-home systems.",17,FG);
        action(content,"Preferred system",preferred.name(),()->{String[] names=new String[DomesticLinks.PROVIDERS.size()];for(int i=0;i<names.length;i++)names[i]=DomesticLinks.PROVIDERS.get(i).name();new AlertDialog.Builder(this).setTitle("Preferred system").setSingleChoiceItems(names,DomesticLinks.PROVIDERS.indexOf(preferred),(d,w)->{prefs.edit().putString("domestic.provider",DomesticLinks.PROVIDERS.get(w).id()).apply();d.dismiss();domestic();}).setNegativeButton("Cancel",null).show();});
        label(content,"Available applications",15,MUTED);
        for(DomesticLinks.Provider p:DomesticLinks.ordered(preferred.id())){boolean available=getPackageManager().getLaunchIntentForPackage(p.packageName())!=null;if(available||p.equals(preferred)){action(content,p.name(),p.status(available),()->{if(!pkg(p.packageName()))toast(p.name()+" is unavailable. Install or enable the app first.");});if(!available)action(content,"Get "+p.name(),"Official Play Store listing",()->{if(!launch(new Intent(Intent.ACTION_VIEW,Uri.parse(p.store()))))toast("No store or browser available.");});}}
        action(content,"Other smart-home application","Choose an installed application",()->open("Other home app",()->chooseApp("Other home app")));
        action(content,"Change other application",null,()->chooseApp("Other home app"));
        gap(content,12);label(content,"Device states, rooms and routines are managed by the selected app. Ordinary does not read device states, send commands or access your accounts.",15,MUTED);
        action(content,"Home-screen shortcut",homeShortcuts().contains("Home controls")?"Shown":"Hidden",()->{toggleHome("Home controls");domestic();});label(content,"Optional. Ordinary continues to work without a connected smart-home system.",13,MUTED);}

    private void travel(){base("Travel");action(content,"Directions","Google Maps · Walk, cycle, transit or drive",this::maps);action(content,"Uber","Open ride application",()->open("Uber",null,"com.ubercab"));action(content,"Tickets and passes",null,this::passes);}
    private void faceTime(){base("FaceTime");label(content,"Join a call using an invitation from an Apple device. Direct incoming and outgoing FaceTime calls are not supported here.",15,MUTED);EditText link=field(content,"FaceTime invitation link","",false);link.setInputType(android.text.InputType.TYPE_CLASS_TEXT|android.text.InputType.TYPE_TEXT_VARIATION_URI);action(content,"Open invitation",null,()->{String url=EssentialLinks.faceTime(link.getText().toString());if(url==null){link.setError("Use an HTTPS link from facetime.apple.com.");return;}if(!launch(new Intent(Intent.ACTION_VIEW,Uri.parse(url))))toast("No compatible browser available.");});label(content,"Your invitation is not saved or sent by Ordinary. The browser handles the call.",13,MUTED);}
    private void maps(){base("Maps");EditText destination=field(content,"Destination or address",mapDraft,false);destination.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){mapDraft=s.toString();}public void afterTextChanged(Editable e){}});String[] modes={"Walking","Cycling","Public transport","Driving"};String[] keys={"walking","bicycling","transit","driving"};Spinner mode=new Spinner(this);ArrayAdapter<String> ad=new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,modes);mode.setAdapter(ad);mode.setSelection(mapMode);mode.setContentDescription("Travel method");mode.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){mapMode=position;}public void onNothingSelected(AdapterView<?> p){}});content.addView(mode,new LinearLayout.LayoutParams(-1,dp(52)));action(content,"Directions",null,()->{String d=destination.getText().toString().trim();if(d.isEmpty()){destination.setError("Enter a destination");destination.requestFocus();return;}String url="https://www.google.com/maps/dir/?api=1&destination="+Uri.encode(d)+"&travelmode="+keys[mode.getSelectedItemPosition()];Intent i=new Intent(Intent.ACTION_VIEW,Uri.parse(url)).setPackage("com.google.android.apps.maps");if(!launch(i)&&!launch(new Intent(Intent.ACTION_VIEW,Uri.parse(url))))toast("No map or browser application available");});action(content,"Open Google Maps",null,()->open("Maps",()->chooseApp("Maps"),"com.google.android.apps.maps"));}
    private OrganiserStore organiser(){return new OrganiserStore(new java.io.File(getFilesDir(),"organiser/entries.properties"));}
    private void migrateOrganiser(){
        if(prefs.getBoolean("organiser.migrated",false))return;
        try{String note=prefs.getString("note","");String tracking=prefs.getString("tracking","");OrganiserStore store=organiser();
            for(String[] legacy:new String[][]{{"note",note},{"tracking",tracking}}){if(legacy[1].trim().isEmpty())continue;String id=UUID.nameUUIDFromBytes(("relay-legacy-"+legacy[0]).getBytes(java.nio.charset.StandardCharsets.UTF_8)).toString();if(store.find(id)!=null)continue;
                boolean n=legacy[0].equals("note");store.put(new OrganiserStore.Entry(id,n?OrganiserStore.Kind.NOTE:OrganiserStore.Kind.PARCEL,n?"Quick note":"Saved delivery",legacy[1],"",n?"":"AUSTRALIA_POST",false));}
            prefs.edit().putBoolean("organiser.migrated",true).commit();
        }catch(Exception e){toast("Previous organiser data has been retained. Migration could not finish.");}
    }
    private List<OrganiserStore.Entry> entries(){migrateOrganiser();try{return organiser().list();}catch(Exception e){toast("Local organiser cannot be read. Existing data has not been replaced.");return null;}}
    private String carrierName(String c){switch(c){case "AUSTRALIA_POST":return "Australia Post";case "DHL":return "DHL";case "FEDEX":return "FedEx";case "UPS":return "UPS";default:return "Other carrier";}}
    private String preview(String s){String v=s.replace('\n',' ').trim();return v.length()>80?v.substring(0,80)+"…":v;}
    private String dateLabel(String v){return java.time.LocalDateTime.parse(v).format(java.time.format.DateTimeFormatter.ofPattern("EEE d MMM, HH:mm",Locale.getDefault()));}
    private void organiserHub(){base("Organiser");action(content,"Today","Agenda and outstanding items",this::today);action(content,"Notes","Quick capture and checklist",this::notes);action(content,"Shopping","Local shopping list",this::shopping);action(content,"Calendar","Appointments and recurring events",this::calendar);action(content,"Reminders","Timed tasks and calendar alerts",this::reminders);action(content,"Deliveries",null,this::deliveries);}
    private void shopping(){base("Shopping");List<OrganiserStore.Entry> all=entries();if(all==null)return;action(content,"Add item",null,()->editor(OrganiserStore.Kind.SHOPPING,null));boolean any=false;for(boolean done:new boolean[]{false,true}){if(done)label(content,"Completed",15,MUTED);for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.SHOPPING&&e.done==done){any=true;checkRow(e);}}if(!any)label(content,"Nothing on your shopping list.",15,MUTED);action(content,"Share outstanding items","Plain-text snapshot, not a live shared list",()->{String shared;try{shared=OrganiserPlan.shoppingText(all);}catch(IllegalArgumentException ex){toast(ex.getMessage());return;}if(shared.equals("Shopping list")){toast("Nothing outstanding to share.");return;}launch(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,shared),"Share shopping list"));});label(content,"Saved locally. Sharing creates a copy; changes are not synchronised.",13,MUTED);}
    private void checkRow(OrganiserStore.Entry e){LinearLayout row=new LinearLayout(this);row.setGravity(Gravity.CENTER_VERTICAL);CheckBox check=new CheckBox(this);check.setText(e.title);check.setTextColor(FG);check.setTextSize(17*scale);check.setMinHeight(dp(54));check.setChecked(e.done);check.setSoundEffectsEnabled(false);row.addView(check,new LinearLayout.LayoutParams(0,-2,1));TextView details=text("Details",14,MUTED);details.setGravity(Gravity.CENTER);details.setMinimumWidth(dp(64));details.setMinimumHeight(dp(54));details.setContentDescription("Details for "+e.title);details.setFocusable(true);details.setSoundEffectsEnabled(false);details.setOnClickListener(v->entryActions(e));row.addView(details);content.addView(row);check.setOnCheckedChangeListener((v,value)->{try{organiser().put(e.completed(value));refreshOrganiser();}catch(Exception ex){refreshOrganiser();toast("Change not saved. Try again.");}});}
    private void reminders(){base("Reminders");List<OrganiserStore.Entry> all=entries();if(all==null)return;action(content,"Reminder alerts",ReminderAlerts.status(this),this::reminderAccess);if(prefs.getBoolean(ReminderAlerts.ENABLED,false)){action(content,"Precise timing",prefs.getBoolean(ReminderAlerts.PRECISE,false)?"Requested":"Off · Approximate",this::reminderPrecision);if(prefs.getBoolean(ReminderAlerts.PRECISE,false)&&!ReminderAlerts.exactAllowed(this))action(content,"Android alarms & reminders access","Optional special access",this::openExactAlarmSettings);}if(prefs.getBoolean(ReminderAlerts.ENABLED,false)&&!ReminderAlerts.allowed(this))action(content,"Android notification settings",null,()->{Intent i=new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE,getPackageName());if(!launch(i))settings(Settings.ACTION_SETTINGS);});action(content,"New reminder",null,()->editor(OrganiserStore.Kind.REMINDER,null));List<OrganiserStore.Entry> sorted=new ArrayList<>();for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.REMINDER)sorted.add(e);sorted.sort(Comparator.comparing((OrganiserStore.Entry e)->e.done).thenComparing(e->java.time.LocalDateTime.parse(e.when)));for(OrganiserStore.Entry e:sorted)action(content,e.title,dateLabel(e.when)+(e.done?" · Complete":ReminderPlan.when(e,java.time.ZoneId.systemDefault())==ReminderPlan.NONE?" · Check local time":ReminderPlan.when(e,java.time.ZoneId.systemDefault())<=System.currentTimeMillis()?" · Due":" · Upcoming"),()->entryActions(e));if(sorted.isEmpty())label(content,"No reminders saved.",15,MUTED);label(content,"Local reminders and explicitly enabled local calendar events can post alerts. Device calendar alerts remain provider-managed. Android may delay or block alerts; use the system alarm or calendar for critical tasks.",14,MUTED);}
    private void chooseEvent(){String[] choices={"One time","Daily","Weekly","Monthly (same date)"};OrganiserStore.Kind[] kinds={OrganiserStore.Kind.EVENT,OrganiserStore.Kind.EVENT_DAILY,OrganiserStore.Kind.EVENT_WEEKLY,OrganiserStore.Kind.EVENT_MONTHLY};new AlertDialog.Builder(this).setTitle("Repeat").setItems(choices,(d,w)->editor(kinds[w],null)).setNegativeButton("Cancel",null).show();}
    private String timedDetail(OrganiserStore.Entry e){return dateLabel(e.when)+(OrganiserPlan.event(e.kind)&&e.kind!=OrganiserStore.Kind.EVENT?" · "+OrganiserPlan.name(e.kind):"");}
    private void calendarHandoff(OrganiserStore.Entry e){try{long start=OrganiserPlan.calendarMillis(java.time.LocalDateTime.parse(e.when),java.time.ZoneId.systemDefault());Intent intent=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.Events.TITLE,e.title).putExtra(CalendarContract.Events.DESCRIPTION,e.body).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,start).putExtra(CalendarContract.EXTRA_EVENT_END_TIME,Math.addExact(start,30*60*1000L));String rule=OrganiserPlan.rule(e.kind);if(!rule.isEmpty())intent.putExtra(CalendarContract.Events.RRULE,rule);new AlertDialog.Builder(this).setTitle("Add to device calendar?").setMessage("Review the date, duration, repeat and alert settings in your calendar app. This creates a separate entry if you save it there; Ordinary cannot verify the save or alert.").setNegativeButton("Cancel",null).setPositiveButton("Continue",(d,w)->{if(!launch(intent))toast("No calendar handler available.");}).show();}catch(IllegalArgumentException ex){toast(ex.getMessage());}catch(Exception ex){toast("Calendar handoff unavailable. Local entry retained.");}}
    private void notes(){base("Notes");List<OrganiserStore.Entry> all=entries();if(all==null)return;action(content,"New note",null,()->editor(OrganiserStore.Kind.NOTE,null));action(content,"New checklist item",null,()->editor(OrganiserStore.Kind.TASK,null));boolean any=false;
        for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.NOTE){any=true;action(content,e.title,preview(e.body),()->entryActions(e));}if(!any)label(content,"No notes yet.",15,MUTED);
        gap(content,12);label(content,"Checklist",17,MUTED);boolean tasks=false;for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.TASK){tasks=true;LinearLayout taskRow=new LinearLayout(this);taskRow.setGravity(Gravity.CENTER_VERTICAL);CheckBox check=new CheckBox(this);check.setText(e.title);check.setTextColor(FG);check.setTextSize(17*scale);check.setMinHeight(dp(54));check.setChecked(e.done);check.setSoundEffectsEnabled(false);taskRow.addView(check,new LinearLayout.LayoutParams(0,-2,1));TextView edit=text("Details",14,MUTED);edit.setGravity(Gravity.CENTER);edit.setMinimumWidth(dp(64));edit.setMinimumHeight(dp(54));edit.setContentDescription("Details for "+e.title);edit.setFocusable(true);edit.setSoundEffectsEnabled(false);edit.setOnClickListener(v->entryActions(e));taskRow.addView(edit);content.addView(taskRow);rule(content);check.setOnCheckedChangeListener((v,checked)->{try{organiser().put(e.completed(checked));refreshOrganiser();}catch(Exception ex){refreshOrganiser();toast("Change not saved. Try again.");}});}if(!tasks)label(content,"Nothing on your checklist.",15,MUTED);}
    private void calendar(){base("Calendar");List<OrganiserStore.Entry> all=entries();if(all==null)return;
        java.time.LocalDate date=calendarDate;DayWindow day=new DayWindow(date,java.time.ZoneId.systemDefault());
        action(content,date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM yyyy",Locale.getDefault())),"Choose date",()->new android.app.DatePickerDialog(this,(v,y,m,dd)->{calendarDate=java.time.LocalDate.of(y,m+1,dd);calendar();},date.getYear(),date.getMonthValue()-1,date.getDayOfMonth()).show());
        action(content,"Previous day",null,()->{calendarDate=date.minusDays(1);calendar();});action(content,"Next day",null,()->{calendarDate=date.plusDays(1);calendar();});if(!date.equals(java.time.LocalDate.now()))action(content,"Go to today",null,()->{calendarDate=java.time.LocalDate.now();calendar();});
        LinearLayout agenda=column();content.addView(agenda);loadAgenda(agenda,localAgenda(all,day,false),day,"Calendar");
        action(content,"New local event","Stored locally; alerts optional after saving",this::chooseEvent);
        action(content,"New device calendar event","Choose account and alert in calendar app",()->{long begin=date.atTime(9,0).atZone(day.zone()).toInstant().toEpochMilli();Intent i=new Intent(Intent.ACTION_INSERT,CalendarContract.Events.CONTENT_URI).putExtra(CalendarContract.EXTRA_EVENT_BEGIN_TIME,begin).putExtra(CalendarContract.EXTRA_EVENT_END_TIME,begin+1800000L);if(!launch(i))toast("No calendar editor available. Local events remain available.");});
        action(content,"Open device calendar","Manage existing events and accounts",()->{if(!launch(new Intent(Intent.ACTION_VIEW,Uri.parse("content://com.android.calendar/time/"+day.start(false)))))chooseApp("Calendar");});
        action(content,"Device calendar",prefs.getBoolean("device_agenda",false)&&calendarGranted()?"Included · read only":"Not included",this::calendarAccess);
        label(content,"Ordinary does not duplicate or migrate calendar records automatically. Device calendar sync and alerts are managed by your calendar provider.",13,MUTED);
        label(content,"All local event records",17,MUTED);ArrayList<OrganiserStore.Entry> events=new ArrayList<>();for(OrganiserStore.Entry e:all)if(OrganiserPlan.event(e.kind))events.add(e);events.sort(Comparator.comparing(e->java.time.LocalDateTime.parse(e.when)));if(events.isEmpty())label(content,"No local event records.",15,MUTED);for(OrganiserStore.Entry e:events)action(content,e.title,timedDetail(e),()->entryActions(e));}
    private List<AgendaRow> localAgenda(List<OrganiserStore.Entry> all,DayWindow day,boolean reminders){List<AgendaRow> local=new ArrayList<>();for(OrganiserStore.Entry e:OrganiserStore.agenda(all,day.date())){if(!reminders&&e.kind==OrganiserStore.Kind.REMINDER)continue;java.time.LocalDateTime dt=OrganiserPlan.occurrence(e,day.date());local.add(new AgendaRow(dt.atZone(day.zone()).toInstant().toEpochMilli(),false,e.title,dt.toLocalTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm"))+(e.kind==OrganiserStore.Kind.REMINDER?" · Reminder (local)":" · Ordinary local")+(day.zone().getRules().getValidOffsets(dt).size()!=1?" · Clock change; review time":""),()->entryActions(e)));}return local;}
    private void loadAgenda(LinearLayout area,List<AgendaRow> local,DayWindow day,String screen){
        renderAgenda(area,local,Collections.emptyList(),day);
        if(!prefs.getBoolean("device_agenda",false)||!calendarGranted()){label(area,"Device calendar not included.",13,MUTED);return;}
        label(area,"Reading device calendar…",13,MUTED);
        providerWorker.execute(()->{try{List<DeviceAgenda.Entry> external=DeviceAgenda.read(this,day);runOnUiThread(()->{if(isDestroyed()||!area.isAttachedToWindow()||!page.equals(screen))return;if(calendarGranted()&&prefs.getBoolean("device_agenda",false))renderAgenda(area,local,external,day);else{renderAgenda(area,local,Collections.emptyList(),day);label(area,"Device calendar access unavailable.",13,MUTED);}});}catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&area.isAttachedToWindow()&&page.equals(screen)){renderAgenda(area,local,Collections.emptyList(),day);label(area,"Device calendar unavailable. Showing local records only.",14,MUTED);}});}});}
    private record AgendaRow(long time,boolean allDay,String title,String detail,Runnable open) {}
    private void today(){
        base("Today");List<OrganiserStore.Entry> all=entries();if(all==null)return;
        java.time.ZoneId zone=java.time.ZoneId.systemDefault();java.time.Instant now=java.time.Instant.now();
        java.time.LocalDate date=now.atZone(zone).toLocalDate();DayWindow day=new DayWindow(date,zone);
        List<OrganiserStore.Entry> earlier=new ArrayList<>(),agendaEntries=new ArrayList<>();
        for(OrganiserStore.Entry e:all){
            if(e.kind==OrganiserStore.Kind.REMINDER&&!e.done&&EverydayProjection.earlierReminder(java.time.LocalDateTime.parse(e.when),now,zone))earlier.add(e);
            else agendaEntries.add(e);
        }
        earlier.sort(Comparator.comparing(e->java.time.LocalDateTime.parse(e.when)));
        label(content,date.format(java.time.format.DateTimeFormatter.ofPattern("EEEE, d MMMM",Locale.getDefault())),17,MUTED);
        if(!earlier.isEmpty()){
            label(content,"Earlier scheduled reminders",17,FG);
            for(OrganiserStore.Entry e:earlier)action(content,e.title,dateLabel(e.when)+" · Still open",()->entryActions(e));
            label(content,"Open records only; notification delivery is not inferred.",13,MUTED);
        }
        label(content,"Agenda",17,MUTED);LinearLayout agenda=column();content.addView(agenda);
        loadAgenda(agenda,localAgenda(agendaEntries,day,true),day,"Today");
        if(!prefs.getBoolean("device_agenda",false)||!calendarGranted())action(content,"Include device calendar","Optional, read only",this::calendarAccess);
        action(content,"Calendar",null,this::calendar);action(content,"Reminders",ReminderAlerts.status(this),this::reminders);
        gap(content,12);action(content,"Capture something","Keep text or review it as a reminder or list item",this::capture);
        label(content,"Whenever convenient",17,MUTED);boolean tasks=false;
        for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.TASK&&!e.done){tasks=true;action(content,e.title,"Checklist",()->entryActions(e));}
        if(!tasks)label(content,"No open checklist items.",15,MUTED);
        action(content,"Notes and checklist",null,this::notes);
        long shoppingCount=all.stream().filter(e->e.kind==OrganiserStore.Kind.SHOPPING&&!e.done).count();
        action(content,"Shopping",shoppingCount==0?"Nothing outstanding":shoppingCount+" outstanding",this::shopping);
        boolean waiting=false;
        for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.PARCEL&&!e.done){if(!waiting)label(content,"Waiting for deliveries",17,MUTED);waiting=true;action(content,e.title,"Saved tracking reference · status not checked",()->entryActions(e));}
        action(content,"Deliveries",null,this::deliveries);
        label(content,"Local and device calendar entries are shown separately by source. Copies added to both may appear twice. Local reminder alerts are optional. No live parcel or mail fetch.",13,MUTED);
    }
    private void renderAgenda(LinearLayout area,List<AgendaRow> local,List<DeviceAgenda.Entry> device,DayWindow day){area.removeAllViews();List<AgendaRow> rows=new ArrayList<>(local);for(DeviceAgenda.Entry e:device){String time=e.allDay()?"All day":(e.begin()<day.start(false)?"Continues from earlier":java.time.Instant.ofEpochMilli(e.begin()).atZone(day.zone()).format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")));rows.add(new AgendaRow(e.begin(),e.allDay(),e.title(),time+" · "+e.calendar(),()->{if(calendarGranted()&&prefs.getBoolean("device_agenda",false))openDeviceEvent(e.id(),e.begin(),e.end());else render(page); }));}rows.sort(Comparator.comparing((AgendaRow r)->!r.allDay()).thenComparingLong(AgendaRow::time).thenComparing(AgendaRow::title));if(rows.isEmpty())label(area,"No events currently shown.",15,MUTED);for(AgendaRow r:rows)action(area,r.title(),r.detail(),r.open());}
    private String readSearchAlias(String tool){
        try{return LauncherRefinements.storedAlias(prefs.getString("find.alias."+tool,""));}
        catch(ClassCastException invalid){return "";}
    }
    private void chooseSearchAlias(){
        String[] tools=LauncherRefinements.TOOLS.toArray(new String[0]);
        new AlertDialog.Builder(this).setTitle("Search vocabulary").setItems(tools,(d,w)->{
            String tool=tools[w], key="find.alias."+tool;
            LinearLayout form=column();form.setPadding(dp(20),dp(8),dp(20),dp(8));
            EditText alias=field(form,"Your search words",readSearchAlias(tool),false);
            alias.setFilters(new InputFilter[]{new InputFilter.LengthFilter(LauncherRefinements.MAX_ALIAS)});
            label(form,"This changes search only. The function and provider keep their original names. Leave empty to remove your words.",13,MUTED);
            AlertDialog dialog=new AlertDialog.Builder(this).setTitle(tool).setView(form).setNegativeButton("Cancel",null).setPositiveButton("Save",null).create();
            dialog.setOnShowListener(v->dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                try{String value=LauncherRefinements.cleanAlias(alias.getText().toString());
                    SharedPreferences.Editor edit=prefs.edit();if(value.isEmpty())edit.remove(key);else edit.putString(key,value);
                    if(!edit.commit()){alias.setError("Could not save search words. Try again.");return;}
                    dialog.dismiss();find();
                }catch(IllegalArgumentException ex){alias.setError(ex.getMessage());}
            }));dialog.show();
        }).setNegativeButton("Cancel",null).show();
    }
    private void find(){base("Find");EditText input=searchField(content,"Find saved information or an action",findQuery);input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});label(content,"People, notes, appointments, lists, deliveries, files and essential tools. Search stays on this device.",14,MUTED);action(content,"Search vocabulary","Optional personal search words",this::chooseSearchAlias);LinearLayout results=column();content.addView(results);label(results,"Preparing local sources…",14,MUTED);migrateOrganiser();
        final List<LocalFind.Item> index=new ArrayList<>();final List<String> unavailable=new ArrayList<>();final boolean[] ready={false};
        Runnable fill=()->{results.removeAllViews();if(!ready[0]){label(results,"Preparing local sources…",14,MUTED);return;}String q=input.getText().toString();List<LocalFind.Item> matches=LocalFind.find(index,q);if(q.trim().isEmpty())label(results,"Enter a name or keyword.",15,MUTED);else if(matches.isEmpty())label(results,"Nothing found in the available local sources.",15,MUTED);else for(LocalFind.Item i:matches)action(results,i.title(),i.kind()+" · "+i.detail(),()->openFind(i));if(matches.size()==30)label(results,"Showing up to 30 results. Refine your search if needed.",13,MUTED);if(!unavailable.isEmpty())label(results,"Unavailable sources: "+String.join(", ",unavailable),13,MUTED);};
        input.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){findQuery=s.toString();fill.run();}public void afterTextChanged(Editable e){}});
        providerWorker.execute(()->{List<LocalFind.Item> built=new ArrayList<>();List<String> missing=new ArrayList<>();try{for(OrganiserStore.Entry e:organiser().list())built.add(new LocalFind.Item(e.kind.name(),e.id,e.title,OrganiserPlan.timed(e.kind)?timedDetail(e):e.kind==OrganiserStore.Kind.PARCEL?carrierName(e.carrier):e.done?"Completed":"Saved locally",e.kind==OrganiserStore.Kind.NOTE?e.body:e.kind==OrganiserStore.Kind.PARCEL?e.body:""));}catch(Exception e){missing.add("Organiser");}
            try{for(MessageStore.Person p:messageStore().list())built.add(new LocalFind.Item("People",p.id,p.name,"Saved contact",p.phone));}catch(Exception e){missing.add("People");}
            try{for(ImportStore.Entry e:ImportSession.store(this).list(null))built.add(new LocalFind.Item(e.kind.equals("passes")?"Pass":"File",e.id,e.name,"Saved locally",e.mime));}catch(Exception e){missing.add("Files");}
            for(String tool:LauncherRefinements.TOOLS){String words=LauncherRefinements.keywords(tool,readSearchAlias(tool));if(tool.equals("Home controls"))words+=" "+DomesticLinks.keywords();built.add(new LocalFind.Item("Tool",tool,tool,"Essential function",words));}
            runOnUiThread(()->{if(results.isAttachedToWindow()&&page.equals("Find")){index.addAll(built);unavailable.addAll(missing);ready[0]=true;fill.run();}});
        });
    }
    private void openFind(LocalFind.Item i){try{switch(i.kind()){case "People":person(i.id());break;case "File":case "Pass":ImportStore.Entry f=attachment(i.id());if(f!=null)localActions(f);else toast("File unavailable.");break;case "Tool":switch(i.id()){case "Phone":phone();break;case "Wallet":case "Digital driver licence":passes();break;case "Clock / alarm":openClock();break;case "Gallery":open(i.id(),()->chooseApp(i.id()));break;case "Calculator":calculator();break;case "Up banking":open("Banking",null,"au.com.up.money");break;case "Uber":open("Uber",null,"com.ubercab");break;case "Weather":open("Weather",null);break;case "Work roster":open("Roster",null);break;case "QR scanner":case "Authenticator":open(i.id(),null);break;default:render(i.id());}break;default:OrganiserStore.Entry e=organiser().find(i.id());if(e!=null)entryActions(e);else toast("Entry unavailable.");}}catch(Exception ex){toast("Record unavailable. Return to Find and try again.");}}
    private void deliveries(){base("Deliveries");List<OrganiserStore.Entry> all=entries();if(all==null)return;action(content,"Add delivery",null,()->editor(OrganiserStore.Kind.PARCEL,null));label(content,"Saved tracking references. Check the carrier for current status.",14,MUTED);boolean any=false;for(OrganiserStore.Entry e:all)if(e.kind==OrganiserStore.Kind.PARCEL){any=true;action(content,e.title,carrierName(e.carrier)+(e.done?" · Received (manual)":" · Status not checked"),()->entryActions(e));}if(!any)label(content,"No deliveries saved.",15,MUTED);}
    private void refreshOrganiser(){ReminderAlerts.reconcile(this,false);render(page);}
    private void entryActions(OrganiserStore.Entry e){ArrayList<String> options=new ArrayList<>();options.add("Edit");if(OrganiserPlan.checkable(e.kind)||e.kind==OrganiserStore.Kind.PARCEL)options.add(e.done?"Mark open":e.kind==OrganiserStore.Kind.PARCEL?"Mark received":"Mark complete");if(e.kind==OrganiserStore.Kind.PARCEL){options.add("Copy tracking number");if(!OrganiserStore.trackingUrl(e).isEmpty())options.add("Open carrier tracking");}if(OrganiserPlan.event(e.kind))options.add(ReminderAlerts.eventAlerts(this).contains(e.id)?"Disable local event alert":"Enable local event alert");if(OrganiserPlan.timed(e.kind))options.add("Add to device calendar");if(e.kind==OrganiserStore.Kind.NOTE)options.add("Share note");options.add("Remove");
        new AlertDialog.Builder(this).setTitle(e.title).setItems(options.toArray(new String[0]),(d,w)->{String choice=options.get(w);switch(choice){case "Edit":editor(e.kind,e);break;case "Mark open":case "Mark complete":case "Mark received":try{organiser().put(e.completed(!e.done));refreshOrganiser();}catch(Exception ex){toast("Change not saved. Try again.");}break;
            case "Copy tracking number":copyPrivateReference(e.body);break;
            case "Open carrier tracking":if(!launch(new Intent(Intent.ACTION_VIEW,Uri.parse(OrganiserStore.trackingUrl(e)))))toast("No browser available.");break;
            case "Share note":launch(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,e.title+"\n\n"+e.body),"Share note"));break;
            case "Enable local event alert":new AlertDialog.Builder(this).setTitle("Enable local event alert?").setMessage("An Ordinary alert can appear at each future occurrence of this local event when Reminder alerts are enabled. Device calendar alerts are separate; avoid enabling both for the same appointment.").setNegativeButton("Cancel",null).setPositiveButton("Enable",(a,b)->{if(ReminderAlerts.setEventAlert(this,e.id,true)){ReminderAlerts.reconcile(this,true);render(page);toast("Local event alert enabled. Check Reminder alerts settings.");}else toast("Alert preference not saved.");}).show();break;
            case "Disable local event alert":if(ReminderAlerts.setEventAlert(this,e.id,false)){ReminderAlerts.reconcile(this,true);render(page);}else toast("Alert preference not saved.");break;
            case "Add to device calendar":calendarHandoff(e);break;
            case "Remove":new AlertDialog.Builder(this).setTitle("Remove "+e.title+"?").setMessage("This removes the saved entry from Ordinary.").setNegativeButton("Keep",null).setPositiveButton("Remove",(a,b)->{try{organiser().remove(e.id);boolean preferenceRemoved=ReminderAlerts.setEventAlert(this,e.id,false);boolean ledgerRemoved=ReminderAlerts.recordRemoved(this);clearDraft("draft."+e.id+".");refreshOrganiser();if(!preferenceRemoved||!ledgerRemoved)toast("Record removed. Alert-state cleanup needs retry.");}catch(Exception ex){toast("Entry could not be removed.");}}).show();break;}}).show();}
    private void clearDraft(String key){prefs.edit().remove(key+"title").remove(key+"body").remove(key+"when").remove(key+"carrier").apply();}
    private void bindDraft(EditText view,String key){view.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){prefs.edit().putString(key,s.toString()).apply();}public void afterTextChanged(Editable e){}});}
    private void editor(OrganiserStore.Kind kind,OrganiserStore.Entry existing){editor(kind,existing,null);}
    private void editor(OrganiserStore.Kind kind,OrganiserStore.Entry existing,OrganiserStore.Entry seed){String key=seed!=null?"capture.draft."+kind.name()+".":"draft."+(existing==null?kind.name():existing.id)+".";if(seed!=null&&!draftPresent(key)){prefs.edit().putString(key+"title",seed.title).putString(key+"body",seed.body).putString(key+"when",seed.when).putString(key+"carrier",seed.carrier).apply();}LinearLayout form=column();form.setPadding(dp(20),dp(8),dp(20),dp(12));ScrollView scroll=new ScrollView(this);scroll.addView(form);label(form,"Title",14,MUTED);EditText title=field(form,"Title",prefs.getString(key+"title",existing==null?(seed==null?"":seed.title):existing.title),false);title.setFilters(new InputFilter[]{new InputFilter.LengthFilter(250)});bindDraft(title,key+"title");
        label(form,kind==OrganiserStore.Kind.PARCEL?"Tracking number":"Details (optional)",14,MUTED);EditText body=field(form,kind==OrganiserStore.Kind.PARCEL?"Tracking number":"Details",prefs.getString(key+"body",existing==null?(seed==null?"":seed.body):existing.body),kind!=OrganiserStore.Kind.PARCEL);if(kind==OrganiserStore.Kind.PARCEL)literalInput(body);body.setFilters(new InputFilter[]{new InputFilter.LengthFilter(kind==OrganiserStore.Kind.PARCEL?200:50000)});bindDraft(body,key+"body");
        final EditText when;if(OrganiserPlan.timed(kind)){label(form,"Local date and time",14,MUTED);when=field(form,"YYYY-MM-DDTHH:MM",prefs.getString(key+"when",existing==null?(seed==null?java.time.LocalDateTime.now().withSecond(0).withNano(0).toString():seed.when):existing.when),false);literalInput(when);bindDraft(when,key+"when");action(form,"Choose date and time",null,()->{java.time.LocalDateTime now;try{now=java.time.LocalDateTime.parse(when.getText());}catch(Exception ex){now=java.time.LocalDateTime.now();}final java.time.LocalDateTime initial=now;new android.app.DatePickerDialog(this,(v,y,m,day)->new android.app.TimePickerDialog(this,(tv,h,min)->when.setText(java.time.LocalDateTime.of(y,m+1,day,h,min).toString()),initial.getHour(),initial.getMinute(),true).show(),initial.getYear(),initial.getMonthValue()-1,initial.getDayOfMonth()).show();});}else when=null;
        final Spinner carrier;if(kind==OrganiserStore.Kind.PARCEL){label(form,"Carrier",14,MUTED);carrier=new Spinner(this);OrganiserStore.Carrier[] choices=OrganiserStore.Carrier.values();String[] names=Arrays.stream(choices).map(c->carrierName(c.name())).toArray(String[]::new);carrier.setAdapter(new ArrayAdapter<>(this,android.R.layout.simple_spinner_dropdown_item,names));try{carrier.setSelection(OrganiserStore.Carrier.valueOf(prefs.getString(key+"carrier",existing==null?(seed==null?"AUSTRALIA_POST":seed.carrier):existing.carrier)).ordinal());}catch(Exception ignored){}carrier.setContentDescription("Carrier");form.addView(carrier,new LinearLayout.LayoutParams(-1,dp(52)));carrier.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener(){public void onItemSelected(AdapterView<?> p,View v,int position,long id){prefs.edit().putString(key+"carrier",choices[position].name()).apply();}public void onNothingSelected(AdapterView<?> p){}});}else carrier=null;
        TextView error=text("",14,FG);error.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);form.addView(error);if(kind==OrganiserStore.Kind.REMINDER)label(form,"Optional local alerts are managed in Reminders. For time-critical tasks, use the device clock or calendar.",13,MUTED);if(kind==OrganiserStore.Kind.EVENT_MONTHLY)label(form,"Repeats on the same date each month; months without that date are skipped.",13,MUTED);label(form,"Edits are retained as you type on a best-effort basis. Keep draft confirms a local save.",13,MUTED);AlertDialog dialog=new AlertDialog.Builder(this).setTitle(existing==null?"New "+OrganiserPlan.name(kind):"Edit "+existing.title).setView(scroll).setNegativeButton("Keep draft",null).setNeutralButton("Discard draft",null).setPositiveButton("Save",null).create();protectReview(dialog);dialog.setOnShowListener(v->{dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setOnClickListener(b->{
            try{
                android.content.SharedPreferences.Editor retained=prefs.edit().putString(key+"title",title.getText().toString()).putString(key+"body",body.getText().toString());
                if(when!=null)retained.putString(key+"when",when.getText().toString());
                if(carrier!=null)retained.putString(key+"carrier",OrganiserStore.Carrier.values()[carrier.getSelectedItemPosition()].name());
                if(!retained.commit()){error.setText("Draft save not confirmed. Keep editing or retry.");return;}
                confirmLocalSave();dialog.dismiss();toast("Draft saved locally.");
            }catch(RuntimeException ex){error.setText("Draft save not confirmed. Keep editing or retry.");}
        });dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->new AlertDialog.Builder(this).setTitle("Discard unsaved changes?").setNegativeButton("Keep editing",null).setPositiveButton("Discard",(d,w)->{if(prefs.edit().remove(key+"title").remove(key+"body").remove(key+"when").remove(key+"carrier").commit())dialog.dismiss();else error.setText("Draft removal not confirmed. Retry before leaving.");}).show());dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{String t=title.getText().toString().trim(),detail=body.getText().toString(),date=when==null?"":when.getText().toString().trim(),c=carrier==null?"":OrganiserStore.Carrier.values()[carrier.getSelectedItemPosition()].name();OrganiserStore.Entry entry=existing==null?OrganiserStore.create(kind,t,detail,date,c):new OrganiserStore.Entry(existing.id,kind,t,detail,date,c,existing.done);try{
            OrganiserStore.validate(entry);
            boolean alertHistoryUnavailable=false;
            if(existing!=null&&OrganiserPlan.timed(kind)&&!java.time.LocalDateTime.parse(existing.when).equals(java.time.LocalDateTime.parse(entry.when))){
                java.time.LocalDateTime mark=null;
                try{mark=ReminderAlerts.watermark(this,existing.id);}
                catch(RuntimeException invalid){alertHistoryUnavailable=true;}
                if(ReminderPlan.Ledger.suppressesEdit(existing,entry,mark)){
                    String timingProblem=ReminderPlan.Ledger.newReminderProblem(entry,java.time.ZoneId.systemDefault(),System.currentTimeMillis());
                    boolean future=timingProblem.isEmpty();
                    String explanation="This record has an alert watermark at "+dateLabel(mark.toString())+". Ordinary will not alert for occurrences at or before it. Create a separate reminder with the edited title, details and date; the original stays unchanged.";
                    if(!future)explanation+=" "+timingProblem;
                    AlertDialog warning=new AlertDialog.Builder(this).setTitle("Earlier alert already reserved")
                        .setMessage(explanation).setNegativeButton("Keep editing",null)
                        .setNeutralButton("Save without earlier alert",(d,w)->{
                            try{organiser().put(entry);clearDraft(key);dialog.dismiss();refreshOrganiser();toast("Saved. Earlier occurrences will not alert.");}
                            catch(Exception ex){error.setText("Could not save. Your draft remains available.");}
                        })
                        .setPositiveButton("Create new reminder",null).create();
                    warning.setOnShowListener(vv->{
                        warning.getButton(AlertDialog.BUTTON_POSITIVE).setEnabled(future);
                        warning.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(bb->{
                            try{
                                OrganiserStore.Entry fresh=ReminderPlan.Ledger.newReminder(entry,java.time.ZoneId.systemDefault(),System.currentTimeMillis());
                                organiser().put(fresh);clearDraft(key);warning.dismiss();dialog.dismiss();refreshOrganiser();
                                toast(prefs.getBoolean(ReminderAlerts.ENABLED,false)?"New reminder saved. Original unchanged.":"New reminder saved. Enable Reminder alerts to receive notifications.");
                            }catch(Exception ex){warning.dismiss();error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Could not create reminder. Your draft remains available.");}
                        });
                    });protectReview(warning);warning.show();return;
                }
            }
            organiser().put(entry);clearDraft(key);dialog.dismiss();refreshOrganiser();if(alertHistoryUnavailable)toast("Record saved. Alert history unavailable; scheduling may be blocked.");else if(seed!=null)toast("Saved locally. The captured text remains available.");
        }catch(Exception ex){error.setText(ex instanceof IllegalArgumentException?ex.getMessage():"Could not save. Your draft remains available.");}});});dialog.show();}
    private void exportOrganiser(){if(entries()==null)return;try{startActivityForResult(new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json").putExtra(Intent.EXTRA_TITLE,"relay-organiser.json"),EXPORT_ORGANISER);}catch(ActivityNotFoundException e){toast("No file picker available.");}}
    private void writeOrganiser(Uri uri){final OrganiserStore store=organiser();new Thread(()->{String result;try{byte[] bytes=store.exportJson().getBytes(java.nio.charset.StandardCharsets.UTF_8);try(java.io.OutputStream out=getContentResolver().openOutputStream(uri,"wt")){if(out==null)throw new java.io.IOException();out.write(bytes);}result="Organiser export written. Saved entries unchanged.";}catch(Exception e){result="Export could not finish. Saved entries unchanged; the destination may contain a partial file.";}final String message=result;runOnUiThread(()->toast(message));},"relay-organiser-export").start();}
    private void connectivity(){base("Connectivity");label(content,"Current connection",17,FG);connectionStatus=text("",15,MUTED);connectionStatus.setPadding(dp(8),dp(8),dp(8),dp(12));content.addView(connectionStatus);refreshConnection();action(content,"Refresh connection",null,this::refreshConnection);gap(content,12);action(content,"Hotspot & tethering","Share your connection with another device",()->{if(!launch(new Intent("android.settings.TETHER_SETTINGS")))settings(Settings.ACTION_WIRELESS_SETTINGS);});label(content,"Android manages hotspot status, connected devices and security. Ordinary does not infer whether tethering is active.",14,MUTED);action(content,"Internet",null,()->nativePanel(Settings.Panel.ACTION_INTERNET_CONNECTIVITY,Settings.ACTION_WIRELESS_SETTINGS));action(content,"Wi-Fi",null,()->nativePanel(Settings.Panel.ACTION_WIFI,Settings.ACTION_WIFI_SETTINGS));action(content,"Mobile network",null,()->settings(Settings.ACTION_WIRELESS_SETTINGS));action(content,"Bluetooth",null,()->settings(Settings.ACTION_BLUETOOTH_SETTINGS));action(content,"Data usage",null,()->{if(!launch(new Intent(Settings.ACTION_DATA_USAGE_SETTINGS)))settings(Settings.ACTION_SETTINGS);});}
    private boolean draftPresent(String prefix){
        for(String part:new String[]{"title","body","when","carrier"})if(prefs.contains(prefix+part))return true;
        return false;
    }
    private void resumeWork(){
        List<String> names=new ArrayList<>();List<Runnable> work=new ArrayList<>();
        names.add("Correspondence drafts");work.add(this::messages);
        try{if(!prefs.getString("capture.source","").isEmpty()){names.add("Captured text");work.add(this::capture);}}catch(RuntimeException invalid){toast("Captured text unavailable. Existing data has not been replaced.");}
        for(OrganiserStore.Kind kind:new OrganiserStore.Kind[]{OrganiserStore.Kind.NOTE,OrganiserStore.Kind.TASK,OrganiserStore.Kind.SHOPPING,OrganiserStore.Kind.EVENT,OrganiserStore.Kind.REMINDER,OrganiserStore.Kind.PARCEL}){
            if(draftPresent("capture.draft."+kind.name()+".")){
                names.add("Captured "+OrganiserPlan.name(kind)+" review");
                work.add(()->editor(kind,null,OrganiserStore.create(kind,"","","",kind==OrganiserStore.Kind.PARCEL?"OTHER":"")));
            }
        }
        for(OrganiserStore.Kind kind:OrganiserStore.Kind.values())if(draftPresent("draft."+kind.name()+".")){
            names.add("New "+OrganiserPlan.name(kind)+" draft");work.add(()->editor(kind,null));
        }
        String note="Only existing local drafts. Saved records remain unchanged.\nAdditional drafts remain accessible through their original screens.";
        try{
            int found=0;for(OrganiserStore.Entry e:organiser().list())if(draftPresent("draft."+e.id+".")){
                if(found++>=32)break;
                names.add("Edit · "+e.title);work.add(()->{try{OrganiserStore.Entry current=organiser().find(e.id);if(current==null){toast("The original record is no longer available. No record was recreated.");return;}editor(current.kind,current);}catch(Exception failure){toast("Draft unavailable. Existing information is unchanged.");}});
            }
        }catch(Exception ex){note+="\nSaved-record drafts could not be inspected.";}
        final String explanation=note;
        AlertDialog d=new AlertDialog.Builder(this).setTitle("Resume work").setItems(names.toArray(new String[0]),(a,i)->{try{work.get(i).run();}catch(RuntimeException failure){toast("Draft could not be opened. Existing information has not been replaced.");}}).setNeutralButton("About",(a,w)->new AlertDialog.Builder(this).setTitle("Retained work").setMessage(explanation).setPositiveButton("Done",null).show()).setNegativeButton("Close",null).create();
        protectReview(d);d.show();
    }
    private void inspectDevice(){
        String[] actions={"Inspect Android settings","Inspect Ordinary permissions","Ordinary settings and recovery"};
        // The overview is a single snapshot, not a polling service or device-health diagnosis.
        new AlertDialog.Builder(this).setTitle("Device inspection").setMessage(DeviceInspection.summary(this)).setPositiveButton("Done",null).setNeutralButton("Inspect / manage",(d,w)->
            new AlertDialog.Builder(this).setTitle("Device and information").setItems(actions,(a,i)->{
                switch(i){case 0:settings(Settings.ACTION_SETTINGS);break;
                    case 1:if(!launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null))))settings(Settings.ACTION_SETTINGS);break;
                    case 2:relaySettings();break;}
            }).setNegativeButton("Cancel",null).show()).show();
    }
    private void tools(){base("Tools");action(content,"Applications","All launchable apps in this profile",()->directory(null));action(content,"Phone",null,this::phone);action(content,"Messages",null,this::messages);action(content,"Mail",null,this::mail);action(content,"Travel",null,this::travel);action(content,"Connectivity",null,this::connectivity);action(content,"Gallery","Open a selected photo application",()->open("Gallery",()->chooseApp("Gallery")));action(content,"Calculator","Offline arithmetic",this::calculator);action(content,"Camera","Photographs and video",this::camera);action(content,"Home controls","Existing smart-home systems",this::domestic);action(content,"Files & camera storage",null,this::files);action(content,"Passes & tickets","Google Wallet and saved documents",this::passes);action(content,"Deliveries","Manual carrier links",this::deliveries);action(content,"Organiser",null,this::organiserHub);action(content,"Calendar",null,this::calendar);action(content,"Today",null,this::today);action(content,"Up banking",null,()->open("Banking",null,"au.com.up.money"));action(content,"Work roster",null,()->open("Roster",null));action(content,"QR scanner",null,()->open("QR scanner",null));action(content,"Weather",null,()->open("Weather",()->{if(!launch(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.bom.gov.au/"))))toast("No browser available.");}));action(content,"Emergency information","Android safety settings",()->settings("android.settings.SAFETY_CENTER"));action(content,"Authenticator",null,()->open("Authenticator",null));action(content,"Browser",null,()->open("Browser",()->{if(!launch(new Intent(Intent.ACTION_VIEW,Uri.parse("https://www.google.com/"))))chooseApp("Browser");}));action(content,"Clock / alarm",null,this::openClock);action(content,"Resume work","Retained local drafts",this::resumeWork);action(content,"Device inspection","Battery, storage, security and ownership",this::inspectDevice);action(content,"Ordinary settings",null,this::relaySettings);}
    private void passes(){base("Passes");action(content,"Google Wallet","Payments, loyalty cards and supported passes",()->open("Wallet",()->chooseApp("Wallet"),"com.google.android.apps.walletnfcrel"));action(content,"Digital driver licence","Official Victorian credential",()->open("Licence",null,"au.gov.vic.service.digitalwallet.citizen","au.gov.vic.myvicroads"));label(content,"Saved tickets and boarding passes",17,FG);library("passes");label(content,"Local documents do not replace dynamic or issuer-controlled tickets. Confirm that your ticket is valid offline before travelling.",14,MUTED);}

    private void files(){base("Files");label(content,"Import originals from a camera card, USB storage or Android files. Copies remain available when the source is disconnected.",15,MUTED);library("files");JSONArray links=readFiles();if(links.length()>0){gap(content,12);label(content,"Earlier document links",17,FG);label(content,"These are links, not local copies. Re-import to keep an independent copy.",13,MUTED);for(int j=0;j<links.length();j++){JSONObject obj=links.optJSONObject(j);if(obj==null)continue;String u=obj.optString("uri"),name=obj.optString("name","Document");action(content,name,"Linked document",()->fileActions(Uri.parse(u),name));}}}
    private void library(String kind){
        importStatus=text("",15,MUTED);importStatus.setPadding(0,dp(8),0,dp(8));importStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_NONE);content.addView(importStatus);
        try{ImportSession.store(this);}catch(Exception e){importStatus.setText("Local storage unavailable.");return;}
        if(ImportSession.running){wasImporting=true;importStatus.setText("Transfer in progress");importHandler.removeCallbacks(watchImports);importHandler.post(watchImports);action(content,"Stop transfer","Keep completed copies",()->{ImportSession.cancel=true;toast("Stopping after the current read. Completed copies remain available.");});}
        else{importStatus.setText(ExportSession.running?"Exporting a copy…":(!ExportSession.result.isEmpty()?ExportSession.result:ImportSession.result));if(ExportSession.running){importHandler.removeCallbacks(watchImports);importHandler.post(watchImports);}action(content,kind.equals("passes")?"Save ticket or pass":"Import originals","Select one or more files",()->pickImport(kind));}
        try{List<ImportStore.Entry> entries=ImportSession.store(this).list(kind);if(entries.isEmpty())label(content,kind.equals("passes")?"No local tickets yet.":"No local files yet.",15,MUTED);for(ImportStore.Entry e:entries)action(content,e.name,android.text.format.Formatter.formatFileSize(this,e.size)+" · Saved locally",()->localActions(e));}
        catch(Exception e){label(content,"The saved file list could not be read. Your originals have not been changed.",15,MUTED);}
        gap(content,10);label(content,"Local copies are private app storage. Export important files before uninstalling or clearing Ordinary data.",13,MUTED);
    }
    private void pickImport(String kind){if(ImportSession.running){toast("A transfer is already running.");return;}Intent i=new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("*/*").putExtra(Intent.EXTRA_ALLOW_MULTIPLE,true).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);try{startActivityForResult(i,kind.equals("passes")?IMPORT_PASSES:IMPORT_FILES);}catch(ActivityNotFoundException e){toast("System file picker unavailable.");}}
    private void localActions(ImportStore.Entry e){new AlertDialog.Builder(this).setTitle(e.name).setItems(new String[]{"Open","Share","Export a copy","File details","Remove local copy"},(d,w)->{
        if(w==4){new AlertDialog.Builder(this).setTitle("Remove local copy?").setMessage("This removes the copy in Ordinary. It does not change the original file on your camera or other storage.").setNegativeButton("Keep",null).setPositiveButton("Remove",(dialog,which)->{if(ImportSession.running||ExportSession.running){toast("Wait until the transfer finishes before removing files.");return;}try{Uri u=localUri(e);revokeUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);ImportSession.store(this).remove(e);refreshLibrary();toast("Local copy removed.");}catch(Exception ex){toast("Could not remove the local copy.");}}).show();return;}
        if(w==2){if(ExportSession.running){toast("An export is already in progress.");return;}exportId=e.id;Intent pick=new Intent(Intent.ACTION_CREATE_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType(e.mime).putExtra(Intent.EXTRA_TITLE,e.name);try{startActivityForResult(pick,EXPORT_FILE);}catch(ActivityNotFoundException ex){toast("System save picker unavailable.");}return;}
        if(w==3){new AlertDialog.Builder(this).setTitle("File details").setMessage(e.name+"\n"+e.mime+"\n"+e.size+" bytes\n\nSHA-256 at import:\n"+e.sha256).setPositiveButton("Close",null).show();return;}
        try{Uri u=localUri(e);Intent i=w==0?new Intent(Intent.ACTION_VIEW).setDataAndType(u,e.mime):new Intent(Intent.ACTION_SEND).setType(e.mime).putExtra(Intent.EXTRA_STREAM,u);i.setClipData(ClipData.newRawUri(e.name,u));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);if(!launch(Intent.createChooser(i,w==0?"Open with":"Share")))toast("No compatible application available.");}catch(Exception ex){toast("The local file is unavailable.");}
    }).show();}
    private Uri localUri(ImportStore.Entry e){return androidx.core.content.FileProvider.getUriForFile(this,getPackageName()+".files",e.data,e.name);}
    private JSONArray readFiles(){try{return new JSONArray(prefs.getString("files","[]"));}catch(JSONException e){return new JSONArray();}}
    private String filename(Uri u){try(Cursor c=getContentResolver().query(u,new String[]{OpenableColumns.DISPLAY_NAME},null,null,null)){if(c!=null&&c.moveToFirst())return c.getString(0);}catch(Exception ignored){}return "Document";}
    @Override protected void onActivityResult(int r,int result,Intent data){super.onActivityResult(r,result,data);if(r==PICK_CALL_CONTACT){if(result==RESULT_OK&&data!=null)acceptCallContact(data.getData());return;}if(r==PICK_CONTACT){if(result==RESULT_OK&&data!=null)acceptContact(data.getData());return;}if(r==RESTORE_ORGANISER){if(result==RESULT_OK&&data!=null&&data.getData()!=null)reviewOrganiserBackup(data.getData());return;}if(r==EXPORT_ORGANISER){if(result==RESULT_OK&&data!=null&&data.getData()!=null)writeOrganiser(data.getData());return;}if(r==EXPORT_FILE){if(result==RESULT_OK&&data!=null&&data.getData()!=null)exportCopy(data.getData());return;}if((r==IMPORT_FILES||r==IMPORT_PASSES)&&result==RESULT_OK&&data!=null){LinkedHashSet<Uri> uris=new LinkedHashSet<>();if(data.getClipData()!=null){for(int j=0;j<data.getClipData().getItemCount();j++){Uri u=data.getClipData().getItemAt(j).getUri();if(u!=null&&"content".equals(u.getScheme()))uris.add(u);}}if(data.getData()!=null&&"content".equals(data.getData().getScheme()))uris.add(data.getData());ExportSession.result="";if(ImportSession.start(this,new ArrayList<>(uris),r==IMPORT_PASSES?"passes":"files")){wasImporting=true;refreshLibrary();}else toast("No files selected or a transfer is already running.");return;}if(r==PICK_FILE&&result==RESULT_OK&&data!=null&&data.getData()!=null){Uri u=data.getData();try{if((data.getFlags()&Intent.FLAG_GRANT_READ_URI_PERMISSION)==0){toast("Provider did not grant read access");return;}getContentResolver().takePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException e){toast("Provider did not grant durable access");return;}JSONArray list=readFiles();for(int j=0;j<list.length();j++){JSONObject o=list.optJSONObject(j);if(o!=null&&u.toString().equals(o.optString("uri"))){files();return;}}try{list.put(new JSONObject().put("uri",u.toString()).put("name",filename(u)));prefs.edit().putString("files",list.toString()).apply();}catch(JSONException ignored){}files();}}
    private void fileActions(Uri u,String name){new AlertDialog.Builder(this).setTitle(name).setItems(new String[]{"Open","Share","Forget link"},(d,w)->{if(w==2){JSONArray old=readFiles(),next=new JSONArray();for(int j=0;j<old.length();j++){JSONObject o=old.optJSONObject(j);if(o!=null&&!u.toString().equals(o.optString("uri")))next.put(o);}prefs.edit().putString("files",next.toString()).apply();try{getContentResolver().releasePersistableUriPermission(u,Intent.FLAG_GRANT_READ_URI_PERMISSION);}catch(SecurityException ignored){}files();return;}try{String mime=getContentResolver().getType(u);if(mime==null)mime="application/octet-stream";Intent i=w==0?new Intent(Intent.ACTION_VIEW).setDataAndType(u,mime):new Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM,u);i.setClipData(ClipData.newRawUri(name,u));i.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);if(!launch(Intent.createChooser(i,w==0?"Open with":"Share with")))toast("No compatible application");}catch(Exception e){toast("File unavailable; reconnect storage or select it again");}}).show();}
    private void chooseApp(String slot){directory(slot);}
    private static final String RECESSED_APPS="directory.recessed.v1";
    private Set<String> recessedApps(){
        try{return LauncherPresentation.read(prefs.getStringSet(RECESSED_APPS,Collections.emptySet()));}
        catch(ClassCastException invalid){return Collections.emptySet();}
    }
    private void manageRecessed(List<ResolveInfo> apps,Runnable refreshed){
        // Use the existing personal-profile directory only. Package identity is shown alongside the label.
        Map<String,String> visible=new LinkedHashMap<>();
        for(ResolveInfo a:apps){String p=a.activityInfo.packageName;
            if(!p.equals(getPackageName())&&LauncherPresentation.validPackage(p))visible.putIfAbsent(p,a.loadLabel(getPackageManager()).toString());}
        List<String> ids=new ArrayList<>(visible.keySet());String[] names=new String[ids.size()];boolean[] checked=new boolean[ids.size()];
        Set<String> staged=new LinkedHashSet<>(recessedApps());
        for(int i=0;i<ids.size();i++){String p=ids.get(i);names[i]=visible.get(p)+"\n"+p;checked[i]=staged.contains(p);}
        AlertDialog dialog=new AlertDialog.Builder(this).setTitle("Recess applications (presentation only)")
            .setMultiChoiceItems(names,checked,(d,w,on)->{
                String p=ids.get(w);
                if(on){if(staged.size()>=LauncherPresentation.MAX_RECESSED&&!staged.contains(p)){
                    ((AlertDialog)d).getListView().setItemChecked(w,false);((AlertDialog)d).setTitle("Maximum 128 recessed applications");return;}
                    staged.add(p);
                }else staged.remove(p);
            }).setNegativeButton("Cancel",null).setNeutralButton("Clear all",null).setPositiveButton("Save",null).create();
        dialog.setOnShowListener(v->{
            dialog.getButton(AlertDialog.BUTTON_NEUTRAL).setOnClickListener(b->{staged.clear();for(int i=0;i<ids.size();i++)dialog.getListView().setItemChecked(i,false);dialog.setTitle("Selection cleared — save to apply");});
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(b->{
                try{Set<String> saved=LauncherPresentation.checked(staged);
                    if(!prefs.edit().putStringSet(RECESSED_APPS,new HashSet<>(saved)).commit()){dialog.setTitle("Could not save — try again");return;}
                    dialog.dismiss();refreshed.run();
                }catch(IllegalArgumentException invalid){dialog.setTitle(invalid.getMessage());}
            });
        });dialog.show();
    }
    private void directory(String slot){
        String nameOfPage=slot==null?"Applications":"Choose "+slot;
        if(!nameOfPage.equals(directoryPage)){directoryPage=nameOfPage;directoryQuery="";}
        base(nameOfPage);
        if(slot!=null)action(content,"Use device default",null,()->{prefs.edit().remove("slot."+slot).apply();goBack();});
        // Keep results immediately after the search field, including with the keyboard visible.
        LinearLayout controls=column();if(slot==null)content.addView(controls);
        EditText search=searchField(content,"Find application",directoryQuery);search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
        LinearLayout rows=column();content.addView(rows);
        List<ResolveInfo> apps=getPackageManager().queryIntentActivities(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),0);
        apps.sort(new ResolveInfo.DisplayNameComparator(getPackageManager()));
        final String[] initial={""};final boolean[] include={false};
        TextView scope=text("",14,MUTED);
        Runnable fill=()->{
            rows.removeAllViews();String q=search.getText().toString().trim().toLowerCase(Locale.ROOT);
            Set<String> recessed=slot==null?recessedApps():Collections.emptySet();
            if(slot==null)scope.setText((include[0]?"Including recessed apps":recessed.isEmpty()?"All applications":"Recessed apps excluded")+(initial[0].isEmpty()?" · All letters":" · Letter "+initial[0]));
            for(ResolveInfo a:apps){String p=a.activityInfo.packageName;if(p.equals(getPackageName()))continue;
                if(!LauncherPresentation.visible(p,recessed,include[0],slot!=null))continue;
                String name=a.loadLabel(getPackageManager()).toString();if(!LauncherRefinements.inBucket(name,initial[0]))continue;
                if(!name.toLowerCase(Locale.ROOT).contains(q)&&!p.toLowerCase(Locale.ROOT).contains(q))continue;
                String detail=slot!=null&&p.equals(prefs.getString("slot."+slot,""))?"Current shortcut · "+p:recessed.contains(p)?"Recessed · "+p:p;
                action(rows,name,detail,()->{if(slot!=null){prefs.edit().putString("slot."+slot,p).apply();goBack();toast(slot+" shortcut saved");}
                    else if(!launch(new Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER).setComponent(new ComponentName(p,a.activityInfo.name))))toast("Application unavailable. Check whether it is still installed.");});
            }
            if(rows.getChildCount()==0)label(rows,"No matching applications.",15,MUTED);
        };
        if(slot==null){
            controls.addView(scope);
            List<String> labels=new ArrayList<>();for(ResolveInfo a:apps)if(!a.activityInfo.packageName.equals(getPackageName()))labels.add(a.loadLabel(getPackageManager()).toString());
            List<String> letters=new ArrayList<>();letters.add("All");letters.addAll(LauncherRefinements.buckets(labels));
            action(controls,"Directory options",null,()->{
                String[] options={include[0]?"Exclude recessed applications":"Include recessed applications","Browse by letter","Manage recessed applications"};
                new AlertDialog.Builder(this).setTitle("Directory options").setItems(options,(d,w)->{
                    if(w==0){include[0]=!include[0];fill.run();}
                    else if(w==1)new AlertDialog.Builder(this).setTitle("Application names").setItems(letters.toArray(new String[0]),(ld,lw)->{initial[0]=lw==0?"":letters.get(lw);fill.run();}).setNegativeButton("Cancel",null).show();
                    else if(w==2)manageRecessed(apps,fill);
                }).setNegativeButton("Cancel",null).show();
            });
        }
        fill.run();search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){directoryQuery=s.toString();fill.run();}public void afterTextChanged(Editable e){}});
    }
    private void relaySettings(){base("Settings");action(content,"Set default home",null,()->{if(Build.VERSION.SDK_INT>=29){RoleManager r=getSystemService(RoleManager.class);if(r!=null&&r.isRoleAvailable(RoleManager.ROLE_HOME)&&!r.isRoleHeld(RoleManager.ROLE_HOME)){try{startActivityForResult(r.createRequestRoleIntent(RoleManager.ROLE_HOME),HOME_ROLE);return;}catch(Exception ignored){}}}settings(Settings.ACTION_HOME_SETTINGS);});action(content,"Change / restore home app",null,()->settings(Settings.ACTION_HOME_SETTINGS));action(content,"Text size",prefs.getBoolean("large",false)?"Large":"Standard",()->{boolean b=!prefs.getBoolean("large",false);prefs.edit().putBoolean("large",b).apply();scale=b?1.15f:1;relaySettings();});for(String name:new String[]{"Messages","Mail","Maps","Wallet","Banking","Browser","Authenticator","Licence","Uber","Roster","QR scanner","Weather","Camera","Gallery","Calculator"})action(content,"Assign "+name,null,()->chooseApp(name));action(content,"Home layout","Choose and reorder shortcuts",this::homeLayout);action(content,"Surface texture",prefs.getBoolean("material.texture",true)?"Fine grain":"Plain",()->{prefs.edit().putBoolean("material.texture",!prefs.getBoolean("material.texture",true)).apply();relaySettings();});action(content,"Protected display",privateDisplay()?"On · selected Ordinary screens":"Off",()->{
            if(!prefs.edit().putBoolean("privacy.protected_display",!privateDisplay()).commit()){toast("Setting could not be saved.");return;}
            relaySettings();
        });label(content,"Protected display restricts screenshots and non-secure display sharing for selected Ordinary screens and capture reviews. It does not protect other apps or guarantee confidentiality.",13,MUTED);action(content,"Sound & attention","Profiles and optional sound previews",this::sensorySettings);action(content,"Device calendar in Today & Calendar",prefs.getBoolean("device_agenda",false)&&calendarGranted()?"Enabled · read only":"Off",this::calendarAccess);action(content,"Message notification dot",prefs.getBoolean("message_indicator",false)?"Enabled if Android access is granted":"Off",()->new AlertDialog.Builder(this).setTitle("Message notification dot").setMessage("Android notification access can expose all notifications. Ordinary only checks active message categories and app identifiers; it does not read message text, store history, dismiss or silence notifications. You can revoke access in Android settings.").setNegativeButton("Turn off",(d,w)->{prefs.edit().putBoolean("message_indicator",false).apply();MessageObserver.refreshIfConnected();relaySettings();}).setNeutralButton("Cancel",null).setPositiveButton("Enable / manage access",(d,w)->{prefs.edit().putBoolean("message_indicator",true).apply();settings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS);relaySettings();}).show());action(content,"Export organiser data","Notes, lists, calendar, reminders and deliveries · JSON",this::exportOrganiser);action(content,"Restore organiser data","Add missing entries from a Ordinary backup",this::pickOrganiserBackup);action(content,"Notification settings","Choose Notifications in Android settings",()->settings(Settings.ACTION_SETTINGS));action(content,"Android settings",null,()->settings(Settings.ACTION_SETTINGS));label(content,"Ordinary 0.8.7-dev / No Internet permission / Optional system-bound notification observer",13,MUTED);}
    private final Handler draftHandler=new Handler(Looper.getMainLooper());
    private final Map<String,MessageStore.Draft> pendingDrafts=new LinkedHashMap<>();
    private final Runnable savePending=()->flushDrafts(true);
    private MessageStore messageStore(){return new MessageStore(new java.io.File(getFilesDir(),"messages/correspondence.properties"));}
    private static String routeLabel(MessageStore.Route r){switch(r){case SMS:return "SMS / MMS";case WHATSAPP:return "WhatsApp";default:return "iMessage";}}
    private String draftKey(String id,MessageStore.Route r){return id+" "+r.name();}
    private boolean flushDrafts(boolean feedback){draftHandler.removeCallbacks(savePending);boolean ok=true;Iterator<Map.Entry<String,MessageStore.Draft>> i=pendingDrafts.entrySet().iterator();while(i.hasNext()){Map.Entry<String,MessageStore.Draft> e=i.next();String[] parts=e.getKey().split(" ");try{messageStore().saveDraft(parts[0],MessageStore.Route.valueOf(parts[1]),e.getValue());i.remove();}catch(Exception ex){ok=false;}}if(!ok&&feedback)toast("Some draft changes could not be saved. Keep Ordinary open and retry; saved versions are unchanged.");return ok;}
    private MessageStore.Draft currentDraft(String id,MessageStore.Route r)throws java.io.IOException{MessageStore.Draft d=pendingDrafts.get(draftKey(id,r));return d!=null?d:messageStore().getDraft(id,r);}
    private void stageDraft(String id,MessageStore.Route r,MessageStore.Draft d){pendingDrafts.put(draftKey(id,r),d);draftHandler.removeCallbacks(savePending);draftHandler.postDelayed(savePending,500);}
    private String dialDraft="";
    private Set<String> closeContacts(){return new HashSet<>(prefs.getStringSet("close_contacts",Collections.emptySet()));}
    private boolean isClose(String id){return closeContacts().contains(id);}
    private void toggleClose(String id){Set<String> ids=closeContacts();if(!ids.remove(id))ids.add(id);prefs.edit().putStringSet("close_contacts",ids).apply();}
    private boolean contactsGranted(){return checkSelfPermission(android.Manifest.permission.READ_CONTACTS)==android.content.pm.PackageManager.PERMISSION_GRANTED;}
    private void nativePhone(){if(!launch(new Intent(Intent.ACTION_DIAL)))toast("No phone application available.");}
    private void openDialNumber(String number){try{String n=PhoneDirectory.dialNumber(number);if(!launch(new Intent(Intent.ACTION_DIAL,Uri.fromParts("tel",n,null))))toast("No phone application available. Your number is unchanged.");}catch(IllegalArgumentException ex){toast(ex.getMessage());}}
    private void phone(){base("Phone");action(content,"Dial a number",null,this::dial);EditText search=searchField(content,"Find a saved person","");LinearLayout rows=column();content.addView(rows);
        try{List<MessageStore.Person> saved=messageStore().list();Set<String> close=closeContacts();Runnable fill=()->{rows.removeAllViews();List<MessageStore.Person> list=PhoneDirectory.ordered(saved,close,search.getText().toString());boolean firstClose=true,firstOther=true;for(MessageStore.Person p:list){if(close.contains(p.id)){if(firstClose){label(rows,"Close contacts",14,MUTED);firstClose=false;}}else if(firstOther){label(rows,"People",14,MUTED);firstOther=false;}action(rows,p.name,p.phone,()->person(p.id));}if(list.isEmpty())label(rows,saved.isEmpty()?"No people saved yet.":"No matching saved people.",15,MUTED);};fill.run();search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){fill.run();}public void afterTextChanged(Editable e){}});}catch(Exception ex){label(rows,"Saved people unavailable. Android phone remains accessible.",15,MUTED);}
        gap(content,12);action(content,"Choose a device contact","One number; no address book permission required",this::pickCallContact);action(content,"Browse device contacts","Optional read-only access",this::devicePeople);action(content,"Add a person",null,this::newPerson);action(content,"Open phone app","Recent calls, voicemail and native dialler",this::nativePhone);label(content,"Calls and incoming call alerts remain managed by Android. Close contacts here are shortcuts, not Do Not Disturb exceptions.",13,MUTED);
    }
    private void dial(){base("Dial");EditText number=field(content,"Phone number",dialDraft,false);number.setInputType(InputType.TYPE_CLASS_PHONE);number.setFilters(new InputFilter[]{new InputFilter.LengthFilter(40)});number.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){dialDraft=s.toString();}public void afterTextChanged(Editable e){}});action(content,"Continue in phone app","Review number and place call there",()->openDialNumber(dialDraft));action(content,"Clear number",null,()->number.setText(""));action(content,"Open native dialler","For service codes and other dialling functions",this::nativePhone);label(content,"Ordinary does not place calls automatically.",13,MUTED);}
    private void pickCallContact(){try{startActivityForResult(new Intent(Intent.ACTION_PICK).setType(ContactsContract.CommonDataKinds.Phone.CONTENT_TYPE),PICK_CALL_CONTACT);}catch(ActivityNotFoundException|SecurityException e){toast("No contact picker available. You can dial manually.");}}
    private void acceptCallContact(Uri uri){if(!page.equals("Phone")||uri==null||!"content".equals(uri.getScheme())||!ContactsContract.AUTHORITY.equals(uri.getAuthority()))return;try(Cursor c=getContentResolver().query(uri,new String[]{ContactsContract.CommonDataKinds.Phone.NUMBER},null,null,null)){if(c==null||!c.moveToFirst())throw new IllegalStateException();dialDraft=PhoneDirectory.dialNumber(c.getString(0));dial();}catch(Exception e){toast("Selected number unavailable. You can dial manually.");}}
    private void devicePeople(){base("Device people");if(!contactsGranted()){label(content,"Browse your device address book without copying it into Ordinary. Android manages account synchronisation.",15,MUTED);action(content,"Allow read-only contact access",null,()->requestPermissions(new String[]{android.Manifest.permission.READ_CONTACTS},CONTACT_ACCESS));label(content,"You can also choose a single contact from Phone without granting access.",13,MUTED);return;}EditText search=searchField(content,"Find a contact","");LinearLayout rows=column();content.addView(rows);label(rows,"Reading device contacts…",15,MUTED);LinearLayout target=content;
        action(content,"Manage contact permission",null,()->launch(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,Uri.fromParts("package",getPackageName(),null))));
        providerWorker.execute(()->{try{DevicePeople.Snapshot snapshot=DevicePeople.read(this);runOnUiThread(()->{if(isDestroyed()||isFinishing()||content!=target||!contactsGranted())return;Runnable fill=()->{rows.removeAllViews();List<PhoneDirectory.Number> matches=PhoneDirectory.results(snapshot.numbers,search.getText().toString());if(snapshot.limited)label(rows,"First 2,000 phone entries loaded. Use Android Contacts for the complete directory.",13,MUTED);if(matches.isEmpty())label(rows,"No matching numbers.",15,MUTED);for(PhoneDirectory.Number n:matches)action(rows,n.name,n.number,()->{if(!contactsGranted()){devicePeople();return;}dialDraft=n.number;dial();});if(matches.size()==PhoneDirectory.MAX_RESULTS)label(rows,"Showing up to 80 matches. Refine your search.",13,MUTED);};fill.run();search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){fill.run();}public void afterTextChanged(Editable e){}});});}catch(Exception e){runOnUiThread(()->{if(!isDestroyed()&&content==target){rows.removeAllViews();label(rows,"Device contacts unavailable. Saved people and native dialling remain available.",15,MUTED);}});}});
    }
    private void messages(){
        base("Messages");label(content,"Correspondence · Local drafts",14,MUTED);
        if(!pendingDrafts.isEmpty())label(content,"Some draft changes are not saved yet.",14,ACCENT);
        action(content,"New person",null,this::newPerson);
        try{
            MessageStore.DirectorySnapshot snapshot=messageStore().directorySnapshot();
            Map<String,EnumSet<MessageStore.Route>> retained=new HashMap<>();
            for(MessageStore.Person p:snapshot.people()){
                EnumSet<MessageStore.Route> routes=EnumSet.noneOf(MessageStore.Route.class);
                for(MessageStore.Route r:MessageStore.Route.values()){
                    MessageStore.Draft pending=pendingDrafts.get(draftKey(p.id,r));
                    if(EverydayProjection.hasDraft(snapshot.hasDraft(p.id,r),pending==null?null:!pending.empty()))routes.add(r);
                }
                retained.put(p.id,routes);
            }
            Set<String> close=closeContacts();
            EditText search=searchField(content,"Find a person","");search.setFilters(new InputFilter[]{new InputFilter.LengthFilter(160)});
            CheckBox draftsOnly=new CheckBox(this);draftsOnly.setText("Retained drafts only");draftsOnly.setTextSize(17*scale);draftsOnly.setTextColor(FG);draftsOnly.setMinHeight(dp(52));draftsOnly.setSoundEffectsEnabled(false);content.addView(draftsOnly);
            label(content,"A retained draft may already have been sent in another application.",13,MUTED);
            LinearLayout rows=column();content.addView(rows);
            Runnable fill=()->{
                rows.removeAllViews();String q=search.getText().toString().trim();
                for(MessageStore.Person p:PhoneDirectory.ordered(snapshot.people(),close,q)){
                    EnumSet<MessageStore.Route> routes=retained.get(p.id);
                    if(draftsOnly.isChecked()){
                        for(MessageStore.Route r:routes)action(rows,p.name,routeLabel(r)+(r==MessageStore.Route.IMESSAGE?" · Draft only, not connected":" · Resume retained draft"),()->compose(p.id,r));
                    }else action(rows,p.name,routes.isEmpty()?routeLabel(p.preferred):"Draft retained",()->person(p.id));
                }
                if(rows.getChildCount()==0)label(rows,draftsOnly.isChecked()?"No matching retained drafts.":q.isEmpty()?"No people saved. Add a person to prepare a message.":"No matching people.",15,MUTED);
            };
            draftsOnly.setOnCheckedChangeListener((v,checked)->fill.run());
            search.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){fill.run();}public void afterTextChanged(Editable e){}});
            fill.run();
        }catch(Exception ex){label(content,"Saved correspondence could not be read. Existing data has been retained.",15,MUTED);}
        gap(content,12);action(content,"SMS / MMS / RCS","Open native messaging; RCS depends on account and carrier",()->open("Messages",()->{if(!launch(new Intent(Intent.ACTION_SENDTO,Uri.parse("smsto:"))))toast("No SMS application available.");},"com.google.android.apps.messaging","com.samsung.android.messaging"));action(content,"Open WhatsApp","Read and receive WhatsApp conversations",()->{if(!pkg("com.whatsapp"))toast("WhatsApp is not available.");});action(content,"Join FaceTime call","Invitation link only",this::faceTime);label(content,"Ordinary does not yet synchronise incoming conversations or delivery receipts. Messages are sent in the selected application.",13,MUTED);
    }
    private void newPerson(){base("Add person");EditText name=field(content,"Name","",false),number=field(content,"Phone number","",false);number.setInputType(android.text.InputType.TYPE_CLASS_PHONE);personName=name;personNumber=number;action(content,"Choose from device contacts","Select one phone number",this::pickContact);action(content,"Save person",null,()->{try{MessageStore.Person p=messageStore().add(name.getText().toString(),number.getText().toString(),MessageStore.Route.SMS);goBack();person(p.id);}catch(Exception ex){toast(ex instanceof IllegalArgumentException?ex.getMessage():"Could not save this person. Existing data is unchanged.");}});label(content,"Saved locally. The contact picker imports only the selected entry; changes do not synchronise automatically.",13,MUTED);}
    private void person(String id){base("Person "+id);try{MessageStore.Person p=messageStore().get(id);label(content,p.name,28,FG);label(content,p.phone,15,MUTED);rule(content);action(content,"Call","Continue in Android phone app",()->openDialNumber(p.phone));action(content,isClose(id)?"Remove from close contacts":"Add to close contacts","Directory shortcuts only; does not change Android notification rules",()->{toggleClose(id);person(id);});action(content,"Write message",routeLabel(p.preferred),()->compose(id,p.preferred));for(MessageStore.Route r:MessageStore.Route.values()){MessageStore.Draft d=currentDraft(id,r);action(content,routeLabel(r),r==MessageStore.Route.IMESSAGE?(!d.empty()?"Draft retained · Not connected":"Not connected · Draft only"):(!d.empty()?"Draft retained":"External composer"),()->compose(id,r));}action(content,"Preferred service",routeLabel(p.preferred),()->{new AlertDialog.Builder(this).setTitle("Preferred service").setItems(new String[]{"SMS / MMS","WhatsApp","iMessage (draft only)"},(dialog,w)->{try{messageStore().prefer(id,MessageStore.Route.values()[w]);person(id);}catch(Exception ex){toast("Preference not saved.");}}).setNegativeButton("Cancel",null).show();});gap(content,8);label(content,"COMPOSER HISTORY",12,MUTED);List<MessageStore.Handoff> h=messageStore().history(id);if(h.isEmpty())label(content,"No composer handoffs yet.",14,MUTED);for(MessageStore.Handoff x:h){label(content,routeLabel(x.route)+" · Composer opened"+(x.attachment?" · Attachment":""),15,FG);label(content,java.text.DateFormat.getDateTimeInstance().format(new Date(x.at))+" · Sending not verified",12,MUTED);rule(content);}action(content,"Remove person","Also removes local drafts and handoff history",()->new AlertDialog.Builder(this).setTitle("Remove "+p.name+"?").setMessage("This removes local Ordinary correspondence data only. Messages in other applications remain unchanged.").setNegativeButton("Keep",null).setPositiveButton("Remove",(d,w)->{if(!flushDrafts(true))return;try{messageStore().remove(id);if(isClose(id))toggleClose(id);goBack();toast("Person removed from Ordinary.");}catch(Exception ex){toast("Could not remove person.");}}).show());}catch(Exception ex){label(content,"This person could not be loaded. Saved data is retained.",15,MUTED);}}
    private ImportStore.Entry attachment(String id)throws java.io.IOException{if(id.isEmpty())return null;for(ImportStore.Entry e:ImportSession.store(this).list(null))if(e.id.equals(id))return e;return null;}
    private void chooseAttachment(String id,MessageStore.Route r,EditText editor,String current){if(!flushDrafts(true))return;try{List<ImportStore.Entry> files=ImportSession.store(this).list(null);if(files.isEmpty()){toast("No saved files. Import a photograph, video or document in Files first.");return;}String[] names=new String[files.size()];for(int i=0;i<files.size();i++){ImportStore.Entry e=files.get(i);names[i]=e.name+" · "+android.text.format.Formatter.formatFileSize(this,e.size);}new AlertDialog.Builder(this).setTitle("Attach a saved file").setItems(names,(d,w)->{try{messageStore().saveDraft(id,r,new MessageStore.Draft(editor.getText().toString(),files.get(w).id));compose(id,r);}catch(Exception ex){toast("Attachment not saved. Your draft remains available.");}}).setNegativeButton("Cancel",null).show();}catch(Exception ex){toast("Saved files are unavailable.");}}
    private void compose(String id,MessageStore.Route r){base("Compose "+id+" "+r.name());try{MessageStore.Person p=messageStore().get(id);MessageStore.Draft initial=currentDraft(id,r);label(content,p.name,28,FG);label(content,routeLabel(r)+" · "+p.phone,15,MUTED);rule(content);EditText editor=field(content,"Message",initial.body,true);editor.setFilters(new InputFilter[]{new InputFilter.LengthFilter(MessageStore.MAX_BODY)});editor.addTextChangedListener(new TextWatcher(){public void beforeTextChanged(CharSequence s,int st,int c,int a){}public void onTextChanged(CharSequence s,int st,int b,int c){stageDraft(id,r,new MessageStore.Draft(s.toString(),initial.attachment));}public void afterTextChanged(Editable e){}});if(!initial.attachment.isEmpty()){ImportStore.Entry e=null;try{e=attachment(initial.attachment);}catch(Exception ignored){}label(content,e==null?"Attachment unavailable. Choose another file or remove it.":"Attached · "+e.name,14,e==null?ACCENT:MUTED);action(content,"Remove attachment",null,()->{stageDraft(id,r,new MessageStore.Draft(editor.getText().toString(),""));if(flushDrafts(true))compose(id,r);});}action(content,"Attach saved file","Photo, video or document · One file per draft",()->chooseAttachment(id,r,editor,initial.attachment));action(content,"Keep draft",null,()->{stageDraft(id,r,new MessageStore.Draft(editor.getText().toString(),initial.attachment));if(flushDrafts(true)){confirmLocalSave();toast("Draft saved locally.");}});if(r!=MessageStore.Route.IMESSAGE)action(content,"Continue in "+routeLabel(r),"Review and send in the messaging application",()->handoff(p,r,new MessageStore.Draft(editor.getText().toString(),initial.attachment)));else label(content,"iMessage is not connected. This draft stays local; no alternative service will be selected automatically.",15,MUTED);action(content,"Clear draft",null,()->new AlertDialog.Builder(this).setTitle("Clear this draft?").setMessage("Other services and external conversations are unchanged.").setNegativeButton("Keep",null).setPositiveButton("Clear",(d,w)->{stageDraft(id,r,new MessageStore.Draft("",""));if(flushDrafts(true))compose(id,r);}).show());label(content,"Drafts are retained separately for each service. Ordinary does not confirm sending or delivery.",13,MUTED);}catch(Exception ex){label(content,"Draft could not be loaded. Existing data has been retained.",15,MUTED);}}
    private void handoff(MessageStore.Person p,MessageStore.Route r,MessageStore.Draft draft){if(MessageStore.capability(r)==MessageStore.Capability.DRAFT_ONLY||draft.empty()){toast("Write a message or attach a file first.");return;}stageDraft(p.id,r,draft);if(!flushDrafts(true))return;try{ImportStore.Entry e=attachment(draft.attachment);if(!draft.attachment.isEmpty()&&e==null){toast("The attached file is unavailable. Choose another or remove it.");return;}Intent intent;boolean chooseRecipient=r==MessageStore.Route.WHATSAPP||e!=null;if(!chooseRecipient){intent=new Intent(Intent.ACTION_SENDTO,Uri.fromParts("smsto",p.phone,null)).putExtra("sms_body",draft.body);}else{String target=r==MessageStore.Route.WHATSAPP?"com.whatsapp":Telephony.Sms.getDefaultSmsPackage(this);if(target==null){toast("No default SMS application is available. Draft retained.");return;}intent=new Intent(Intent.ACTION_SEND).setPackage(target).setType(e==null?"text/plain":e.mime).putExtra(Intent.EXTRA_TEXT,draft.body);if(e!=null){Uri u=localUri(e);intent.putExtra(Intent.EXTRA_STREAM,u);intent.setClipData(ClipData.newRawUri(e.name,u));intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);}}Runnable openComposer=()->{if(!launch(intent)){toast("Messaging application unavailable. Your draft is retained.");return;}try{messageStore().recordHandoff(p.id,r,System.currentTimeMillis(),e!=null);toast("Composer opened. Draft retained until you clear it.");}catch(Exception ex){toast("Composer opened; local handoff history could not be saved. Draft retained.");}};if(chooseRecipient)new AlertDialog.Builder(this).setTitle("Continue in "+routeLabel(r)+"?").setMessage("Select "+p.name+" ("+p.phone+") in the messaging application and review the attachment or text before sending. Ordinary cannot select the recipient for this handoff.").setNegativeButton("Keep draft",null).setPositiveButton("Continue",(d,w)->openComposer.run()).show();else openComposer.run();}catch(Exception ex){toast("Could not prepare the message. Your draft is retained.");}}

    private AttentionPolicy.Mode attentionMode(){try{return AttentionPolicy.Mode.valueOf(prefs.getString("attention_mode","EVERYDAY"));}catch(IllegalArgumentException e){return AttentionPolicy.Mode.EVERYDAY;}}
    private void sensorySettings(){base("Sound & attention");label(content,"Silence is the default for routine information.",17,FG);AttentionPolicy.Mode current=attentionMode();String[] names={"Everyday","Quiet","Focus","Rest"};action(content,"Preferred Ordinary profile",names[current.ordinal()],()->new AlertDialog.Builder(this).setTitle("Preferred Ordinary profile").setSingleChoiceItems(names,current.ordinal(),(d,w)->{prefs.edit().putString("attention_mode",AttentionPolicy.Mode.values()[w].name()).apply();d.dismiss();sensorySettings();}).setNegativeButton("Cancel",null).show());label(content,"This preference is saved for future Ordinary message delivery. It does not change Android sound settings or other apps.",14,MUTED);for(AttentionPolicy.Kind k:new AttentionPolicy.Kind[]{AttentionPolicy.Kind.MESSAGE,AttentionPolicy.Kind.PRIORITY_MESSAGE,AttentionPolicy.Kind.GROUP,AttentionPolicy.Kind.MAIL,AttentionPolicy.Kind.DELIVERY,AttentionPolicy.Kind.REMINDER,AttentionPolicy.Kind.CALL,AttentionPolicy.Kind.ALARM}){String n=k.name().toLowerCase(java.util.Locale.ROOT).replace('_',' ');AttentionPolicy.Signal signal=AttentionPolicy.defaultSignal(current,k);label(content,Character.toUpperCase(n.charAt(0))+n.substring(1)+" · "+(signal==AttentionPolicy.Signal.NATIVE?"Android manages":signal.name().toLowerCase(java.util.Locale.ROOT)),15,FG);}gap(content,12);action(content,"Local save confirmation",prefs.getBoolean("feedback.local.confirm",false)?"Tactile confirmation in Everyday profile":"Off",()->{
            if(!prefs.edit().putBoolean("feedback.local.confirm",!prefs.getBoolean("feedback.local.confirm",false)).commit()){toast("Setting could not be saved.");return;}
            sensorySettings();
        });action(content,"Preview sounds and vibrations","Plays only when selected",this::soundPreviews);action(content,"Android sound settings",null,()->settings(Settings.ACTION_SOUND_SETTINGS));action(content,"Android Do Not Disturb",null,()->{if(!launch(new Intent("android.settings.ZEN_MODE_SETTINGS")))settings(Settings.ACTION_SETTINGS);});}
    private void soundPreviews(){base("Sound previews");if(sensory==null)sensory=new SensoryPreview(this);label(content,"Listen or feel a single example. Android silent and Do Not Disturb settings are respected. No profile is applied automatically.",15,MUTED);String[] purposes={"Ordinary message","Priority message","Reminder","Action required","Call motif","Alarm motif"};int i=0;for(SensoryPreview.Cue cue:SensoryPreview.Cue.values()){gap(content,8);label(content,cue.label+" · "+purposes[i++],17,FG);action(content,"Play "+cue.label+" sound",null,()->toast(sensory.play(cue,true)));action(content,"Feel "+cue.label+" vibration",null,()->toast(sensory.play(cue,false)));}action(content,"Stop preview",null,()->{sensory.stop();toast("Preview stopped.");});}
    private void pickOrganiserBackup(){try{startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("application/json"),RESTORE_ORGANISER);}catch(ActivityNotFoundException e){toast("No file picker available.");}}
    private void reviewOrganiserBackup(Uri uri){new Thread(()->{try{final List<OrganiserStore.Entry> incoming;try(java.io.InputStream in=getContentResolver().openInputStream(uri)){incoming=OrganiserBackup.read(in);}runOnUiThread(()->{if(isFinishing()||isDestroyed())return;new AlertDialog.Builder(this).setTitle("Restore organiser data").setMessage(incoming.size()+" entries in this backup. Missing entries will be added; identical entries will be skipped. If any existing entry differs, nothing will be imported. Drafts and files are not included. New timed items cannot be imported yet.").setNegativeButton("Cancel",null).setPositiveButton("Restore",(d,w)->{restoreReviewedOrganiser(incoming);}).show();});}catch(Exception e){runOnUiThread(()->{if(!isFinishing()&&!isDestroyed())toast("Backup could not be read. Existing entries are unchanged.");});}},"relay-backup-review").start();}
    private void importMessage(String message){
        new AlertDialog.Builder(this).setTitle("Import not started").setMessage(message).setPositiveButton("OK",null).show();
    }
    private void restoreReviewedOrganiser(List<OrganiserStore.Entry> incoming){
        ReminderAlerts.ImportReadiness ready=ReminderAlerts.beforeImport(this);
        if(ready!=ReminderAlerts.ImportReadiness.READY){
            importMessage(ready==ReminderAlerts.ImportReadiness.DEFERRED
                ?"A reminder was due. Your import has not started. Try again when you're ready."
                :ready==ReminderAlerts.ImportReadiness.REVIEWED
                    ?"Reminder status changed. Your import has not started. Try again when you're ready."
                :ready==ReminderAlerts.ImportReadiness.PENDING
                    ?"Your reminder is still pending. Your import has not started."
                    :"Import could not start. Check your organiser data and reminder status.");
            return;
        }
        try{
            int added=organiser().merge(incoming);
            // Only non-timed additions can reach here; leave the original
            // generation, pending registration, ledger and outbox untouched.
            toast(added==0?"All entries already available.":added+" entries restored. Existing entries unchanged.");
        }catch(OrganiserStore.TimedImportUnavailable e){
            importMessage("New timed items cannot be imported yet. Nothing was added. Existing entries are unchanged.");
        }catch(Exception e){
            toast("Restore could not finish. Existing entries are unchanged. Check for conflicts or an invalid backup.");
        }
    }
}
