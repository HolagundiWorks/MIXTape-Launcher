package com.codex.carbonaudio;

import android.Manifest;
import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.AudioManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.TextView;

import org.videolan.libvlc.MediaPlayer;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.io.InputStream;
import java.util.Locale;

/** The cassette player, which is swiped to change the station and tapped for the list, the list of stations and the equalizer. */
public final class MainActivity extends Activity implements RadioService.Listener {
    // The front plate of a hi-fi, engraved, with dark windows and glowing writing; setSkin() chooses the colours
    private int WINDOW, INK, MUTED;
    private int GLOW;      // writing in the windows
    private int LED;       // lamps, and what is chosen on the plate
    /** The dark skin like a portable CD player of around 1990: black rubber, and calculator writing on an amber liquid crystal. */
    private boolean black;
    /** The light skin of today: flat, in white, grey and black with one red, round shapes and writing in dots. */
    private boolean modern;
    private static final String[] SKINS = {"SILVER", "BLACK", "MODERN"};
    private int skin;
    private static final int GRID=12;      // the one gap between the parts of the modern skin
    private static final int CARD=Color.rgb(250,250,250);      // the white parts of the modern skin
    private static final int REDDISH=Color.rgb(206,58,42);      // the second colour printed on the black skin
    private Typeface engraved;
    private Typeface pixels;      // the writing of the song display; the modern skin sets it in dots
    private static final int LINE = Color.rgb(141, 141, 141);
    private static final int RAISED = Color.rgb(120, 112, 100);
    private static final int ORANGE = Color.rgb(242, 92, 0);
    // The cassettes of the list, printed in few colours
    private static final int CREAM = Color.rgb(240, 233, 219);
    private static final int RED = Color.rgb(211, 38, 42);
    private static final int AMBER = Color.rgb(226, 110, 48);
    private static final int YELLOW = Color.rgb(236, 184, 60);
    private static final int BLACK = Color.BLACK;

    private final List<Station> visible = new ArrayList<>();
    private final Handler handler = new Handler();
    /** Null until the service is connected. */
    private RadioService radio;
    private StationAdapter adapter;
    private ListView list;
    private CassetteView cassette;
    private ReelsView reels;
    /** How far the wheels have turned, in degrees; kept so that they go on from where they stood. */
    private float turned;
    private PianoKey play;
    private VolumeKnob volume;
    private NeedleMeter meter;
    private SongDisplay display;
    private Clicks clicks;
    /** Slow to load or draw, so they are kept while the app is open: the picture of the cassette, the metal of the door and the last cassette with its key. */
    private Bitmap photo,plate,body;
    private String bodyOf="";
    private FrameLayout host;
    private final Button[] tabs = new Button[Station.GROUPS.length];
    private android.widget.ScrollView groupScroll;
    private String groupInView = "";
    private boolean htcBeatsActive;
    private MediaPlayer.Equalizer equalizer;
    /** The faders of the equalizer, in dB. */
    private float[] curve=new float[Tone.BANDS];
    private String eqProfile="FLAT";
    private int activeCustom=-1;
    private boolean eqEnabled=true;
    /** The left of the front holds one of three pages, side by side; the meter, the knob and the keys beside it always stay. */
    private static final int CASSETTE=0,STATIONS=1,EQUALIZER=2;
    private FrameLayout pane;
    private View[] pages=new View[3];
    private int currentPage=CASSETTE;
    private PianoKey lists,sliders;
    private boolean turning;
    private float swipeDownX,swipeDownY;
    private boolean swipeBlocked;
    /** What a swipe moves, and whether the finger has taken hold of it. */
    private FrameLayout frame;
    private boolean held,changing,sideways;
    private final Runnable pulse = new Runnable() {
        @Override public void run() {
            if (adapter != null && currentPage == STATIONS) adapter.notifyDataSetChanged();
            if (volume != null) volume.refresh();
            if (black && meter != null && light != (wantsLight() ? 1 : 0)) { meter.invalidate(); display.invalidate(); }
            handler.postDelayed(this, 450);
        }
    };

    private final ServiceConnection connection = new ServiceConnection() {
        @Override public void onServiceConnected(ComponentName name, IBinder binder) {
            radio = ((RadioService.LocalBinder) binder).service();
            radio.setListener(MainActivity.this);
            restoreEq();
            showFront();
        }
        @Override public void onServiceDisconnected(ComponentName name) { radio = null; }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        setVolumeControlStream(AudioManager.STREAM_MUSIC);
        enableHtcBeats();
        android.content.SharedPreferences look = getSharedPreferences("mixtape_look", MODE_PRIVATE);
        clicks = new Clicks(this);
        setSkin(look.getInt("skin", look.getBoolean("black", false) ? 1 : 0));
        host = new FrameLayout(this);
        setContentView(host);
        if (Build.VERSION.SDK_INT >= 28) {           // the background goes round the camera hole, the content beside it
            WindowManager.LayoutParams window = getWindow().getAttributes();
            window.layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES;
            getWindow().setAttributes(window);
            host.setOnApplyWindowInsetsListener((v, insets) -> {
                android.view.DisplayCutout hole = insets.getDisplayCutout();
                if (hole == null) v.setPadding(0, 0, 0, 0);
                else v.setPadding(hole.getSafeInsetLeft(), hole.getSafeInsetTop(), hole.getSafeInsetRight(), hole.getSafeInsetBottom());
                return insets;
            });
        }
        showFront();
        bindService(new Intent(this, RadioService.class), connection, BIND_AUTO_CREATE);
        // The notification with the controls needs a yes from Android 13 on; the radio plays without it too.
        if (Build.VERSION.SDK_INT >= 33 && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, 1);
    }

    private void setSkin(int which) {
        skin = which < 0 || which >= SKINS.length ? 0 : which;
        black = skin == 1; modern = skin == 2;
        WINDOW = look(Color.rgb(24, 23, 21), Color.rgb(255, 188, 62), Color.rgb(10, 10, 10));
        INK = look(Color.rgb(38, 34, 30), Color.rgb(236, 235, 242), Color.rgb(18, 18, 18));
        MUTED = look(Color.rgb(68, 60, 50), Color.rgb(176, 174, 192), Color.rgb(92, 92, 92));
        GLOW = look(Color.rgb(57, 255, 20), Color.rgb(48, 34, 14), Color.rgb(246, 246, 246));
        LED = look(Color.rgb(196, 40, 24), Color.rgb(255, 188, 62), Color.rgb(215, 25, 33));
        if (pixels == null) pixels = Typeface.createFromAsset(getAssets(), "fonts/vt323.ttf");
        clicks.skin(skin);
        engraved = modern ? Typeface.create(Typeface.MONOSPACE, Typeface.BOLD) : Typeface.create("sans-serif-medium", Typeface.NORMAL);
        plate = null;                                                // the door is drawn anew
        getWindow().setBackgroundDrawable(new FrontPlate(false));    // also beside the camera hole
        getSharedPreferences("mixtape_look", MODE_PRIVATE).edit().putInt("skin", skin).remove("black").apply();
    }
    private int look(int silver, int dark, int light) { return modern ? light : black ? dark : silver; }
    /** A colour of the light metal, or in the black skin soft matte rubber, which hardly gets lighter or darker. */
    private int metal(int red, int green, int blue) {
        if (modern) { int light = 122 + 26 * (red + green + blue) / 765; return Color.rgb(light, light - 5, light - 9); }
        if (!black) return Color.rgb(red, green, blue);
        int dark = 27 + 17 * (red + green + blue) / 765;
        return Color.rgb(dark, dark, dark + 1);
    }
    /** A dark line or gap between two parts. */
    private int gap(int red, int green, int blue) { return look(Color.rgb(red, green, blue), Color.rgb(15, 15, 16), Color.rgb(40, 40, 40)); }
    /** The light on an edge, which rubber hardly has and the flat modern skin not at all. */
    private int shine(int alpha) { return modern ? Color.TRANSPARENT : Color.argb(black ? alpha / 11 : alpha, 255, 252, 244); }
    private int shadow(int alpha, int red, int green, int blue) { return black || modern ? Color.argb(modern ? alpha * 2 / 3 : alpha, 0, 0, 0) : Color.argb(alpha, red, green, blue); }
    /** The radius of a corner; rubber has no sharp ones. */
    private float corner(float metal) { return dp(modern ? metal * 3.2f : black ? metal * 2.2f : metal); }

    // Writing in the windows: in the font of the paint, or in the black skin in calculator segments where these have all letters
    private final java.util.Map<String, Bitmap> written = new java.util.HashMap<>();
    private float segmentHeight(Paint p) { return p.getTextSize() * (p.getTypeface() == engraved ? .86f : .62f); }
    private static float cell(char one) { return one == '.' || one == ',' || one == ':' ? .34f : one == ' ' ? .5f : .8f; }
    /** From dot to dot in the writing of the modern skin, or 0 where the text is set in a font. */
    private int pitch(Paint p, String text) { return modern && p.getTypeface() == pixels && Dots.fits(Dots.fold(text)) ? Math.max(2, Math.round(p.getTextSize() * .07f)) : 0; }
    private void writeDots(Canvas c, Paint p, String text, float x, float y, int pitch) {
        String folded = Dots.fold(text), key = folded + "\n" + pitch + "\n" + (p.getColor() | 0xff000000);
        Bitmap line = written.get(key);
        if (line == null) {
            if (written.size() > 60) written.clear();
            line = Bitmap.createBitmap(Math.max(1, folded.length() * (Dots.WIDE + 1) * pitch), Dots.HIGH * pitch, Bitmap.Config.ARGB_8888);
            Canvas on = new Canvas(line);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            q.setColor(p.getColor() | 0xff000000);
            for (int i = 0; i < folded.length(); i++) for (int column = 0; column < Dots.WIDE; column++) for (int row = 0; row < Dots.HIGH; row++)
                if (Dots.lit(folded.charAt(i), column, row)) on.drawCircle((i * (Dots.WIDE + 1) + column + .5f) * pitch, (row + .5f) * pitch, pitch * .46f, q);
            written.put(key, line);
        }
        if (p.getTextAlign() != Paint.Align.LEFT) x -= wide(p, text) / (p.getTextAlign() == Paint.Align.CENTER ? 2 : 1);
        p.clearShadowLayer();
        c.drawBitmap(line, Math.round(x), Math.round(y - Dots.HIGH * pitch), p);
    }
    private float wide(Paint p, String text) {
        int pitch = pitch(p, text);
        if (pitch > 0) return (Dots.fold(text).length() * (Dots.WIDE + 1) - 1) * pitch;
        String folded = black ? Segments.fold(text) : "";
        if (!black || !Segments.fits(folded)) return p.measureText(text);
        float cells = 0;
        for (char one : folded.toCharArray()) cells += cell(one);
        return cells * segmentHeight(p);
    }
    private String fit(Paint p, String text, float room) {
        String kept = text;
        while (kept.length() > 4 && wide(p, kept) > room) kept = kept.substring(0, kept.length() - 2);
        return kept.equals(text) ? text : kept.trim() + "...";
    }
    private void write(Canvas c, Paint p, String text, float x, float y) {
        int pitch = pitch(p, text);
        if (pitch > 0) { writeDots(c, p, text, x, y, pitch); return; }
        String folded = black ? Segments.fold(text) : "";
        if (!black || !Segments.fits(folded)) { c.drawText(text, x, y, p); return; }
        float high = segmentHeight(p);
        int colour = p.getColor() | 0xff000000, room = (int) Math.ceil(high * .3f);
        String key = folded + "\n" + high + "\n" + colour;
        Bitmap line = written.get(key);                              // drawn once, as shapes are too slow to draw for every frame
        if (line == null) {
            if (written.size() > 60) written.clear();
            line = Bitmap.createBitmap((int) Math.ceil(wide(p, text)) + 2 * room, (int) Math.ceil(high) + 2 * room, Bitmap.Config.ARGB_8888);
            Canvas on = new Canvas(line);
            on.translate(room, room + high);
            android.graphics.Path path = segments(folded, high);
            Paint q = new Paint(Paint.ANTI_ALIAS_FLAG);
            q.setColor(colour); q.setStyle(Paint.Style.STROKE); q.setStrokeWidth(high * .2f); q.setStrokeJoin(Paint.Join.ROUND); q.setAlpha(26); on.drawPath(path, q);      // the soft shadow of the crystal
            q.setStyle(Paint.Style.FILL); q.setAlpha(15); on.drawPath(segments(folded.replaceAll("[^ .,:]", String.valueOf(Segments.ALL)), high), q);      // the strokes that are not lit
            q.setAlpha(255); on.drawPath(path, q);
            written.put(key, line);
        }
        if (p.getTextAlign() != Paint.Align.LEFT) x -= wide(p, text) / (p.getTextAlign() == Paint.Align.CENTER ? 2 : 1);
        p.clearShadowLayer();
        c.drawBitmap(line, Math.round(x - room), Math.round(y - high - room), p);
    }
    /** The strokes of a line of text that stands on y = 0, leaning a little, with pointed ends. */
    private static android.graphics.Path segments(String text, float high) {
        android.graphics.Path path = new android.graphics.Path();
        float left = high * .1f, width = high * .54f, thick = high * .055f, lean = .1f;
        for (char one : text.toCharArray()) {
            if (one == '.' || one == ',' || one == ':') {
                path.addRect(left, -thick * 2.6f, left + thick * 2.6f, 0, android.graphics.Path.Direction.CW);
                if (one == ':') path.addRect(left + high * .06f, -high * .72f, left + high * .06f + thick * 2.6f, -high * .72f + thick * 2.6f, android.graphics.Path.Direction.CW);
            } else if (one == '•') path.addRect(left + width / 2 - thick * 1.5f, -high * .5f - thick * 1.5f, left + width / 2 + thick * 1.5f, -high * .5f + thick * 1.5f, android.graphics.Path.Direction.CW);
            int strokes = Segments.of(one);
            for (int i = 0; i < Segments.STROKES.length; i++) {
                if ((strokes >> i & 1) == 0) continue;
                float[] ends = Segments.STROKES[i];
                float y0 = (ends[1] - 1) * high, y1 = (ends[3] - 1) * high, x0 = left + ends[0] * width - y0 * lean, x1 = left + ends[2] * width - y1 * lean;
                float far = (float) Math.hypot(x1 - x0, y1 - y0), dx = (x1 - x0) / far, dy = (y1 - y0) / far, gap = high * .018f;
                x0 += dx * gap; y0 += dy * gap; x1 -= dx * gap; y1 -= dy * gap;
                float ax = dx * thick, ay = dy * thick;
                path.moveTo(x0, y0);
                path.lineTo(x0 + ax - ay, y0 + ay + ax); path.lineTo(x1 - ax - ay, y1 - ay + ax);
                path.lineTo(x1, y1);
                path.lineTo(x1 - ax + ay, y1 - ay - ax); path.lineTo(x0 + ax + ay, y0 + ay - ax);
                path.close();
            }
            left += cell(one) * high;
        }
        return path;
    }

    /** The amber light behind the displays of the black skin, from 0 to 1: on while the radio plays and for a while after a touch. */
    private float light=1;
    private long lightAt,touchedAt=android.os.SystemClock.uptimeMillis();
    private boolean wantsLight(){return currentPage==EQUALIZER||radio!=null&&radio.wanted()||android.os.SystemClock.uptimeMillis()-touchedAt<8000;}
    /** Takes light off a display that has just been drawn. */
    private void dim(Canvas c,View on,Paint p){
        if(!black)return;long now=android.os.SystemClock.uptimeMillis();float step=Math.min(100,now-lightAt)/1000f;lightAt=now;
        light=wantsLight()?Math.min(1,light+step*5):Math.max(0,light-step);
        if(light<1){p.setStyle(Paint.Style.FILL);p.setColor(Color.argb(Math.round(135*(1-light)),52,38,16));c.drawRoundRect(new RectF(dp(3),dp(3),on.getWidth()-dp(3.5f),on.getHeight()-dp(3.5f)),corner(2),corner(2),p);}
        if(light!=(wantsLight()?1:0))on.postInvalidateDelayed(30);
    }
    private void wake(){touchedAt=android.os.SystemClock.uptimeMillis();if(black&&light<1){meter.invalidate();display.invalidate();}}

    @Override public void onRadioChanged() {
        if (cassette != null) { cassette.show(); display.show(); reels.invalidate(); }
        if (play != null) showPlayState();
        if (adapter != null) adapter.notifyDataSetChanged();
    }

    /** Builds the front anew, for the start and for another skin, and stays on the page that is open. */
    private void showFront() {
        int first=list==null?0:list.getFirstVisiblePosition();
        host.removeAllViews();host.setBackground(new FrontPlate(true));pages=new View[3];adapter=null;held=turning=false;
        LinearLayout deck=row();deck.setGravity(Gravity.CENTER_VERTICAL);host.addView(deck,new FrameLayout.LayoutParams(-1,-1));
        pane=new FrameLayout(this);
        deck.addView(pane,new LinearLayout.LayoutParams(0,-1,1f));deck.addView(controls(),new LinearLayout.LayoutParams(dp(182),-1));
        page(CASSETTE);page(currentPage).setVisibility(View.VISIBLE);if(currentPage!=CASSETTE)pages[CASSETTE].setVisibility(View.INVISIBLE);else pages[CASSETTE].setVisibility(View.VISIBLE);
        if(currentPage==STATIONS)list.setSelection(first);
        final FrameLayout mine=pane;pane.postDelayed(()->{if(mine==pane&&radio!=null){page(STATIONS);page(EQUALIZER);}},700);      // ready for the first press of a key
        showPlayState();
    }

    /** A page, built when it is first needed and hidden until it is turned to. */
    private View page(int which) {
        if(pages[which]==null){View made=which==CASSETTE?cassettePage():which==STATIONS?stationsPage():equalizerPage();made.setVisibility(View.INVISIBLE);pages[which]=made;pane.addView(made,0,new FrameLayout.LayoutParams(-1,-1));}
        return pages[which];
    }

    /** Slides to a page; the stations are then at the one that plays. */
    private void turnTo(int which) {
        if(which==currentPage||turning||changing||held||radio==null)return;
        final View come=page(which),go=pages[currentPage];int way=which>currentPage?1:-1;
        if(which==STATIONS)list.setSelection(Math.max(0,visible.indexOf(radio.station())-2));
        turning=true;currentPage=which;come.setTranslationX(way*pane.getWidth());come.setVisibility(View.VISIBLE);
        go.animate().translationX(-way*pane.getWidth()).setDuration(240).start();
        come.animate().translationX(0).setDuration(240).withEndAction(()->{go.setVisibility(View.INVISIBLE);go.setTranslationX(0);turning=false;}).start();
        showPlayState();
    }

    /** The song display and the cassette in its deck. */
    private View cassettePage() {
        frame=new FrameLayout(this);held=changing=false;
        cassette=new CassetteView(this);cassette.setOnClickListener(v->{clicks.buzz(20);turnTo(STATIONS);});frame.addView(cassette,new FrameLayout.LayoutParams(-1,-1));
        reels=new ReelsView(this,cassette.picture);frame.addView(reels,new FrameLayout.LayoutParams(-1,-1));
        DeckDoor door=new DeckDoor(this);door.addView(frame);display=new SongDisplay(this);door.addView(display);flag=null;if(modern){flag=new FlagView(this);door.addView(flag);}
        cassette.show();display.show();return door;
    }

    /** The meter, the switch of the skins, the volume knob and the keys, which stay on every page. */
    private View controls() {
        meter=new NeedleMeter(this);volume=new VolumeKnob(this);
        PlateSwitch skins=new PlateSwitch(this,SKINS[skin],skin/2f,v->{setSkin((skin+1)%SKINS.length);showFront();});
        KeyBlock keys=new KeyBlock(this);
        play=keys.add(new PianoKey(this,PianoKey.PLAY,"PLAY",v->{if(radio!=null&&!radio.wanted())radio.toggle();turnTo(CASSETTE);}));
        keys.add(new PianoKey(this,PianoKey.STOP,"STOP",v->{if(radio!=null&&radio.wanted())radio.toggle();}));
        lists=keys.add(new PianoKey(this,PianoKey.LIST,"LIST",v->turnTo(currentPage==STATIONS?CASSETTE:STATIONS)));
        sliders=keys.add(new PianoKey(this,PianoKey.SLIDERS,"EQUALIZER",v->turnTo(currentPage==EQUALIZER?CASSETTE:EQUALIZER)));      // PLAY or a second press of either goes back to the cassette
        LinearLayout right=column();
        if(modern){                // from the top of the song display to the bottom of the deck
            right.setPadding(dp(GRID),dp(GRID),dp(GRID),dp(GRID));right.setClipToPadding(false);
            FrameLayout tall=card();            // one card: the round meter with the light beside it, and in the opposite corner the knob with the switch at its left
            FrameLayout.LayoutParams first=new FrameLayout.LayoutParams(dp(84),dp(84),Gravity.LEFT|Gravity.TOP);first.leftMargin=first.topMargin=dp(GRID);tall.addView(meter,first);
            tall.addView(volume,new FrameLayout.LayoutParams(-1,-1));
            FrameLayout.LayoutParams beside=new FrameLayout.LayoutParams(dp(40),dp(62),Gravity.LEFT|Gravity.TOP);beside.leftMargin=dp(4);beside.topMargin=dp(132);tall.addView(skins,beside);
            LinearLayout.LayoutParams rest=new LinearLayout.LayoutParams(-1,0,1f);rest.bottomMargin=dp(GRID);right.addView(tall,rest);
            LinearLayout.LayoutParams low=new LinearLayout.LayoutParams(-1,dp(54));low.leftMargin=low.rightMargin=-Math.round(dp(2.3f));right.addView(keys,low);      // so that the first and the last key end with the card
            return right;}
        right.setGravity(Gravity.CENTER_HORIZONTAL);right.setPadding(0,dp(11),0,dp(22));      // from the top of the song display to the bottom of the door
        right.addView(meter,new LinearLayout.LayoutParams(dp(166),dp(72)));right.addView(new View(this),new LinearLayout.LayoutParams(1,0,1f));      // as high as the song display
        LinearLayout turn=row();LinearLayout.LayoutParams level=new LinearLayout.LayoutParams(dp(40),dp(62));level.topMargin=Math.round(volume.middle())-dp(31);      // the switch of the skins, level with the knob
        turn.addView(skins,level);turn.addView(volume,new LinearLayout.LayoutParams(dp(134),dp(142)));
        right.addView(turn,new LinearLayout.LayoutParams(dp(174),dp(142)));
        right.addView(new View(this),new LinearLayout.LayoutParams(1,0,1f));right.addView(keys,new LinearLayout.LayoutParams(dp(174),dp(82)));
        return right;
    }
    /** A white card of the modern skin, with the corners and the fine outline of its deck. */
    private GradientDrawable flat(int corner){GradientDrawable back=new GradientDrawable();back.setColor(CARD);back.setCornerRadius(dp(corner));back.setStroke(1,gap(0,0,0));return back;}
    private FrameLayout card(){FrameLayout card=new FrameLayout(this);card.setBackground(flat(36));return card;}

    private void showPlayState() {
        meter.show(radio==null?"":radio.statusText().split("  •  ")[0],radio!=null&&radio.state()==RadioService.State.PLAYING);
        volume.refresh();play.setActivated(radio!=null&&radio.wanted());           // the key stays down, as on a tape deck
        lists.setActivated(currentPage==STATIONS);sliders.setActivated(currentPage==EQUALIZER);
    }

    /** A heading in dots on the plate of the modern skin. */
    private final class DotLabel extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final String text;private final boolean middle;
        DotLabel(Context c,String text,int size,boolean middle){super(c);this.text=text;this.middle=middle;p.setTypeface(pixels);p.setTextSize(dp(size));p.setTextAlign(middle?Paint.Align.CENTER:Paint.Align.LEFT);p.setColor(INK);setContentDescription(text);}
        @Override protected void onDraw(Canvas c){write(c,p,text,middle?getWidth()/2f:0,(getHeight()+Dots.HIGH*pitch(p,text))/2f);}
    }
    /** The groups on the left, and the stations of the chosen one as a stack of cassettes on the right. */
    private View stationsPage() {
        LinearLayout screen=row();
        LinearLayout side=column();side.setPadding(dp(12),dp(modern?6:16),0,dp(10));screen.addView(side,new LinearLayout.LayoutParams(dp(144),-1));
        TextView name=label("MIXTape",24,INK,true);name.setTypeface(Typeface.create("sans-serif-black",Typeface.NORMAL));name.setTextScaleX(1.25f);side.addView(modern?new DotLabel(this,"MIXTape",36,false):name,new LinearLayout.LayoutParams(-1,dp(30)));
        TextView what=label("INTERNET RADIO",8,INK,true);what.setGravity(Gravity.CENTER_VERTICAL);android.graphics.drawable.Drawable logo=getDrawable(R.drawable.logo_mark).mutate();logo.setTint(INK);logo.setBounds(0,0,dp(22),dp(12));what.setCompoundDrawables(logo,null,null,null);what.setCompoundDrawablePadding(dp(6));side.addView(what,new LinearLayout.LayoutParams(-1,dp(18)));
        groupInView="";
        LinearLayout groups=column();groupScroll=new android.widget.ScrollView(this);groupScroll.setVerticalScrollBarEnabled(false);groupScroll.setVerticalFadingEdgeEnabled(true);groupScroll.setFadingEdgeLength(dp(24));groupScroll.addView(groups);side.addView(groupScroll,new LinearLayout.LayoutParams(-1,0,1f));
        for(int i=0;i<tabs.length;i++){final String one=Station.GROUPS[i];tabs[i]=button(one.toUpperCase(Locale.US),12,INK,v->{clicks.buzz(20);for(int at=0;at<visible.size();at++)if(visible.get(at).group.equals(one)){list.setSelection(at);break;}});tabs[i].setBackgroundColor(Color.TRANSPARENT);tabs[i].setElevation(0);tabs[i].setStateListAnimator(null);tabs[i].setMinHeight(0);tabs[i].setMinimumHeight(0);tabs[i].setPadding(0,0,0,0);tabs[i].setGravity(Gravity.LEFT|Gravity.CENTER_VERTICAL);groups.addView(tabs[i],new LinearLayout.LayoutParams(-1,dp(34)));}
        FrameLayout stack=new FrameLayout(this);LinearLayout.LayoutParams rest=new LinearLayout.LayoutParams(0,-1,1f);if(modern){rest.leftMargin=dp(GRID);rest.rightMargin=-dp(GRID);}screen.addView(stack,rest);      // the modern cassettes end where its deck does
        list=new ListView(this);list.setBackgroundColor(Color.TRANSPARENT);list.setDivider(null);list.setDividerHeight(0);list.setSelector(android.R.color.transparent);list.setVerticalScrollBarEnabled(false);list.setClipToPadding(false);list.setPadding(0,dp(14),0,dp(14));
        adapter=new StationAdapter();list.setAdapter(adapter);list.setOnItemClickListener((p,v,pos,id)->{clicks.buzz(20);radio.play(visible.get(pos));turnTo(CASSETTE);});
        list.setOnScrollListener(new android.widget.AbsListView.OnScrollListener(){
            public void onScrollStateChanged(android.widget.AbsListView view,int state){}
            public void onScroll(android.widget.AbsListView view,int first,int shown,int all){int at=view.pointToPosition(view.getWidth()/2,view.getHeight()/3);if(at<0)at=first;showLanguage(at<visible.size()?visible.get(at).group:"");}
        });
        stack.addView(list,new FrameLayout.LayoutParams(-1,-1));
        fillList();return screen;
    }

    /** The stations of all languages in one row. */
    private void fillList() {
        visible.clear();if(radio!=null)visible.addAll(radio.stations());
        adapter.notifyDataSetChanged();
    }
    /** Marks at the side the language or style of the stations that are in view, and scrolls there. */
    private void showLanguage(String group) {
        if(!group.equals(groupInView)){groupInView=group;int at=java.util.Arrays.asList(Station.GROUPS).indexOf(group);if(at>=0)groupScroll.post(()->groupScroll.smoothScrollTo(0,tabs[at].getTop()-(groupScroll.getHeight()-tabs[at].getHeight())/2));}
        for(int i=0;i<tabs.length;i++){int color=Station.GROUPS[i].equals(group)?LED:INK;if(tabs[i].getCurrentTextColor()!=color)tabs[i].setTextColor(color);}
    }

    /** Draws the page of the equalizer anew after a change. */
    private void refreshEqualizer() {
        View old=pages[EQUALIZER];pages[EQUALIZER]=null;View made=page(EQUALIZER);made.setVisibility(old.getVisibility());pane.removeView(old);
    }

    private View equalizerPage() {
        int w=(int)Math.floor((host.getWidth()-host.getPaddingLeft()-host.getPaddingRight())/dp(1f))-182,end=modern?w:w-14,edge=modern?GRID:11,apart=modern?GRID:8,part=(end-edge-apart)*68/100;FrameLayout page=new FrameLayout(this),stage=new FrameLayout(this);page.addView(stage,new FrameLayout.LayoutParams(-1,dp(360),Gravity.CENTER));
        stage.addView(new PlateSwitch(this,eqEnabled?"ON":"OFF",eqEnabled,v->{eqEnabled=!eqEnabled;saveEq();refreshEqualizer();}),modern?frameAt(end-27,3,40,42):frameAt(end-40,1,40,42));
        TextView title=label("GRAPHIC EQUALIZER",15,INK,false);title.setTypeface(engraved);title.setGravity(Gravity.CENTER);stage.addView(modern?new DotLabel(this,"GRAPHIC EQUALIZER",18,false):title,modern?frameAt(edge,8,170,34):frameAt(w/2-85,6,170,34));
        TextView dsp=label(htcBeatsActive?"HTC BEATS":"SOFTWARE EQ",8,htcBeatsActive?LED:MUTED,false);dsp.setTypeface(engraved);dsp.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);stage.addView(dsp,frameAt(modern?end-104:end-116,modern?8:6,70,34));
        if(radio!=null&&Cleaner.available()){
            stage.addView(new PlateSwitch(this,radio.cleaning(),v->{radio.setCleaning((radio.cleaning()+1)%3);refreshEqualizer();}),modern?frameAt(end-159,3,44,42):frameAt(edge,1,44,42));
            TextView cleaner=label("SOUND CLEANER",8,MUTED,false);cleaner.setTypeface(engraved);cleaner.setGravity((modern?Gravity.RIGHT:Gravity.LEFT)|Gravity.CENTER_VERTICAL);stage.addView(cleaner,modern?frameAt(end-242,8,78,34):frameAt(edge+50,6,90,34));
        }
        stage.addView(new FaderBank(this),modern?frameAt(edge,48,end-edge,216):frameAt(11,44,end-11,222));
        LinearLayout presets=row(),customs=row();
        for(final String name:Tone.PRESETS)presets.addView(new PlateSwitch(this,name,activeCustom<0&&name.equals(eqProfile),v->{applyEqProfile(name);refreshEqualizer();}),new LinearLayout.LayoutParams(0,-1,1f));
        for(int i=0;i<3;i++){final int slot=i;customs.addView(new PlateSwitch(this,"CUSTOM "+(i+1),activeCustom==i,v->{loadCustomEq(slot);refreshEqualizer();}),new LinearLayout.LayoutParams(0,-1,1f));}
        for(LinearLayout box:new LinearLayout[]{presets,customs}){GradientDrawable line=new GradientDrawable();line.setColor(Color.TRANSPARENT);line.setCornerRadius(dp(4));line.setStroke(Math.max(1,dp(1)),MUTED);box.setBackground(modern?flat(25):line);box.setPadding(dp(modern?GRID:4),dp(2),dp(modern?GRID:4),dp(2));}
        int low=modern?276:273;stage.addView(presets,frameAt(edge,low,part,50));stage.addView(customs,frameAt(edge+part+apart,low,end-edge-apart-part,50));
        TextView note=label(activeCustom>=0?"MOVE THE FADERS  •  DOUBLE TAP FOR ZERO  •  SAVED AS YOU GO":"FACTORY PRESET  •  CHOOSE A CUSTOM SLOT TO MOVE THE FADERS",7,MUTED,false);note.setTypeface(engraved);note.setGravity(Gravity.CENTER);stage.addView(note,frameAt(edge,modern?332:325,end-edge,15));
        return page;
    }

    private void applyEqProfile(String profile){activeCustom=-1;eqProfile=profile;curve=Tone.preset(profile);tune();}
    /** A slot of your own; one not used yet starts from the curve that is on. */
    private void loadCustomEq(int slot){
        activeCustom=slot;eqProfile="CUSTOM "+(slot+1);SharedPreferences saved=getSharedPreferences("mixtape_eq",MODE_PRIVATE);
        if(saved.contains("custom_"+slot+"_band_0"))for(int i=0;i<curve.length;i++)curve[i]=saved.getFloat("custom_"+slot+"_band_"+i,0f);else saveCurve();
        tune();
    }
    private void saveCurve(){SharedPreferences.Editor edit=getSharedPreferences("mixtape_eq",MODE_PRIVATE).edit();for(int i=0;i<curve.length;i++)edit.putFloat("custom_"+activeCustom+"_band_"+i,curve[i]);edit.apply();}
    /** Sets the player's filters so that the curve is heard as it is drawn, as loud as it can be without distorting. */
    private void tune(){
        float[] filters=Tone.filters(curve);equalizer=MediaPlayer.Equalizer.create();equalizer.setPreAmp(Tone.preamp(filters));
        for(int i=0;i<Math.min(filters.length,MediaPlayer.Equalizer.getBandCount());i++)equalizer.setAmp(i,filters[i]);saveEq();
    }
    /** Keeps the choice and gives it to the player. */
    private void saveEq(){getSharedPreferences("mixtape_eq",MODE_PRIVATE).edit().putString("profile",eqProfile).putInt("slot",activeCustom).putBoolean("enabled",eqEnabled).apply();if(radio!=null)radio.setEqualizer(eqEnabled?equalizer:null);}
    private void restoreEq(){SharedPreferences saved=getSharedPreferences("mixtape_eq",MODE_PRIVATE);eqEnabled=saved.getBoolean("enabled",true);int slot=saved.getInt("slot",-1);if(slot>=0)loadCustomEq(slot);else applyEqProfile(saved.getString("profile","FLAT"));}
    private void enableHtcBeats(){
        if(!"HTC".equalsIgnoreCase(Build.MANUFACTURER))return;
        try{AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);Method m=AudioManager.class.getMethod("setParameters",String.class);m.invoke(audio,"global_effect=Beats");htcBeatsActive=true;}catch(Exception ignored){htcBeatsActive=false;}
    }
    private String formatFrequency(float hz){return hz>=1000?String.format(Locale.US,"%.1fk",hz/1000f):String.format(Locale.US,"%.0fHz",hz);}

    @Override protected void onStart(){super.onStart();handler.removeCallbacks(pulse);handler.post(pulse);}
    @Override protected void onStop(){handler.removeCallbacks(pulse);super.onStop();}
    @Override protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override public void onBackPressed(){if(currentPage!=CASSETTE)turnTo(CASSETTE);else super.onBackPressed();}
    /** A swipe up or down on the cassette changes the station; one to the side does nothing, there or on the list, not even as a tap. The pages are turned with the keys. */
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        int what=event.getActionMasked();float dx=event.getX()-swipeDownX,dy=event.getY()-swipeDownY;
        if(what==MotionEvent.ACTION_DOWN){wake();swipeDownX=event.getX();swipeDownY=event.getY();held=false;swipeBlocked=currentPage==EQUALIZER||turning||pane==null||swipeDownX<host.getPaddingLeft()||swipeDownX>host.getPaddingLeft()+pane.getRight();}
        boolean handled=held||super.dispatchTouchEvent(event);
        if(swipeBlocked)return handled;
        if(what==MotionEvent.ACTION_MOVE){
            boolean along=Math.abs(dy)>=Math.abs(dx),far=Math.max(Math.abs(dx),Math.abs(dy))>dp(10);
            if(far&&along&&currentPage==STATIONS&&!held){swipeBlocked=true;return handled;}      // the list scrolls
            if(!held&&!turning&&!changing&&radio!=null&&far){
                held=true;sideways=!along;MotionEvent end=MotionEvent.obtain(event);end.setAction(MotionEvent.ACTION_CANCEL);super.dispatchTouchEvent(end);end.recycle();   // no longer a tap
            }
            if(held&&!sideways)frame.setTranslationY(dy);
        }else if(held&&(what==MotionEvent.ACTION_UP||what==MotionEvent.ACTION_CANCEL)){
            held=false;if(sideways)return true;if(what==MotionEvent.ACTION_UP&&Math.abs(dy)>dp(50))changeCassette(dy<0?1:-1);else frame.animate().translationY(0).setDuration(150).start();
        }
        return handled;
    }

    /** Slides the cassette out and the next (1) or previous (-1) one in from the other side. */
    private void changeCassette(int direction){
        if(changing||radio==null)return;
        clicks.buzz(20);
        final FrameLayout moving=frame;final float away=((View)moving.getParent()).getHeight();changing=true;
        moving.animate().translationY(-direction*away).setDuration(160).withEndAction(()->{
            if(radio!=null)radio.skip(direction);
            moving.setTranslationY(direction*away);
            moving.animate().translationY(0).setDuration(220).withEndAction(()->{if(moving==frame)changing=false;}).start();
        }).start();
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (radio != null) radio.setListener(null);
        unbindService(connection);
        clicks.release();
        super.onDestroy();
    }

    private final class StationAdapter extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public Station getItem(int p) { return visible.get(p); }
        public long getItemId(int p) { return p; }
        public View getView(int p, View reuse, ViewGroup parent) {
            SpineView spine = reuse instanceof SpineView ? (SpineView) reuse : new SpineView(MainActivity.this);
            spine.show(getItem(p), p);
            return spine;
        }
    }

    private final java.util.Map<String,Typeface> fonts=new java.util.HashMap<>();
    private Typeface font(Station one){
        String name=one==null?"allison":one.font;Typeface font=fonts.get(name);
        if(font==null){try{font=Typeface.createFromAsset(getAssets(),"fonts/"+name+".ttf");}catch(RuntimeException missing){font=Typeface.DEFAULT_BOLD;}fonts.put(name,font);}
        return font;
    }
    /** The size at which a font looks as large as the others: by its capitals, except for the two pens with their tall loops. */
    private float evenSize(Station one,float capital){
        String name=one==null?"allison":one.font;if(name.equals("allison"))return capital*2.35f;if(name.equals("allura"))return capital*1.75f;
        Paint p=new Paint();p.setTypeface(font(one));p.setTextSize(100);android.graphics.Rect box=new android.graphics.Rect();p.getTextBounds("H",0,1,box);return capital*100f/Math.max(30,box.height());
    }

    /** A station as the spine of a cassette in its clear case. The one that plays is ON AIR and pulled out of the stack. */
    private final class SpineView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.SUBPIXEL_TEXT_FLAG);
        private final Typeface bold=Typeface.create("sans-serif-black",Typeface.NORMAL),small=Typeface.create("sans-serif-medium",Typeface.NORMAL);
        /** How far each lies from the left, in hundredths of the free space, so that the stack looks put down by hand. */
        private final int[] places={62,24,4,66,22,48,72,30,10};
        private Station station;private int at;private boolean on,failed;private String note="",seen="";
        SpineView(Context c){super(c);setLayoutParams(new ListView.LayoutParams(-1,-2));}
        /** Drawn 430 units wide and made smaller to fit, with room to lie about. */
        private float size(int width){return Math.min(1,(width-dp(52))/(float)dp(430));}
        @Override protected void onMeasure(int width,int height){int w=MeasureSpec.getSize(width);setMeasuredDimension(w,Math.max(1,Math.round(dp(56)*size(w))));}
        void show(Station one,int position){
            NowPlaying now=radio.nowPlaying();station=one;at=position;on=one==radio.station()&&radio.wanted();failed=radio.hasFailed(one);
            note=on?(radio.state()!=RadioService.State.PLAYING?radio.statusText():now.isSong()?now.title+(now.artist.isEmpty()?"":"  •  "+now.artist):now.programme.isEmpty()?one.place:now.programme)
                    :failed?"NOT ANSWERING":one.place.toUpperCase(Locale.ROOT)+(one.songs?"  ♪":"");
            String all=one.url+at+on+failed+note;if(all.equals(seen))return;seen=all;
            setContentDescription(one.name+", "+one.group+", "+note+(on?", on air":""));invalidate();
        }
        @Override protected void onDraw(Canvas c){
            float k=size(getWidth()),w=dp(430),h=dp(54),free=getWidth()-w*k-dp(12),x=on?free:free*places[at%places.length]/110f;
            c.save();c.translate(x,dp(1));c.scale(k,k);if(failed)c.saveLayerAlpha(0,0,w,h,110);
            drawCase(c,w,h);
            RectF label=new RectF(dp(12),dp(6),w-dp(12),h-dp(6));c.save();c.clipRect(label);c.translate(label.left,label.top);float lw=label.width(),lh=label.height();
            if(on)drawOnAir(c,lw,lh);else switch(at%7){
                case 0:drawStripes(c,lw,lh);break;case 1:drawBlack(c,lw,lh);break;case 2:drawRed(c,lw,lh);break;case 3:drawRuled(c,lw,lh);break;
                case 4:drawLines(c,lw,lh);break;case 5:drawRedPen(c,lw,lh);break;default:drawBands(c,lw,lh);}
            c.restore();
            p.setColor(modern?Color.TRANSPARENT:Color.argb(34,255,255,255));c.drawRect(dp(4),dp(4),w-dp(4),h*.34f,p);   // the light on the plastic
            if(failed)c.restore();c.restore();
        }
        private void drawCase(Canvas c,float w,float h){
            if(modern){p.setStyle(Paint.Style.FILL);p.setColor(WINDOW);c.drawRoundRect(new RectF(0,0,w,h),dp(4),dp(4),p);return;}
            p.setStyle(Paint.Style.FILL);p.setColor(Color.BLACK);p.setShader(new android.graphics.LinearGradient(0,0,0,h,new int[]{Color.rgb(120,121,124),Color.rgb(30,30,32),Color.rgb(12,12,13),Color.rgb(84,85,88)},new float[]{0,.12f,.86f,1},android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(0,0,w,h),dp(3),dp(3),p);p.setShader(null);
            p.setColor(Color.BLACK);c.drawRect(dp(9),dp(4),w-dp(9),h-dp(4),p);
            p.setColor(Color.rgb(205,207,209));for(float x:new float[]{dp(2),w-dp(5)}){c.drawRoundRect(new RectF(x,h*.2f,x+dp(3),h*.42f),dp(1),dp(1),p);c.drawRoundRect(new RectF(x,h*.58f,x+dp(3),h*.8f),dp(1),dp(1),p);}
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(Color.argb(150,225,227,229));c.drawRoundRect(new RectF(dp(1),dp(1),w-dp(1),h-dp(1)),dp(3),dp(3),p);p.setStyle(Paint.Style.FILL);
        }
        private void fill(Canvas c,int color,float l,float t,float r,float b){p.setColor(color);c.drawRect(l,t,r,b,p);}
        /** Text as large as fits between two sizes; aligned to the left, middle or right of x. */
        private void write(Canvas c,String text,Typeface face,int color,float most,float least,float room,float x,float y,Paint.Align align){
            p.setTypeface(face);p.setColor(color);p.setTextAlign(align);float size=most;p.setTextSize(size);while(size>least&&p.measureText(text)>room)p.setTextSize(--size);
            String shown=text;while(shown.length()>2&&p.measureText(shown)>room)shown=shown.substring(0,shown.length()-2).trim()+"…";c.drawText(shown,x,y,p);p.setTextAlign(Paint.Align.LEFT);
        }
        private void pen(Canvas c,int color,float room,float x,float y,Paint.Align align){float size=evenSize(station,dp(14));write(c,station.name,font(station),color,size,size*.55f,room,x,y,align);}
        private void note(Canvas c,int color,float room,float x,float y,Paint.Align align){write(c,note,small,color,dp(7),dp(6),room,x,y,align);}
        private void upright(Canvas c,String text,int color,float size,float x,float h){c.save();c.rotate(-90,x,h/2);p.setLetterSpacing(.04f);write(c,text,bold,color,size,dp(5),h-dp(4),x,h/2+size*.35f,Paint.Align.CENTER);p.setLetterSpacing(0);c.restore();}
        private String number(){return String.format(Locale.US,"%02d",at+1);}

        private void drawStripes(Canvas c,float w,float h){fill(c,CREAM,0,0,w,h);fill(c,BLACK,0,0,dp(16),h);fill(c,BLACK,w-dp(16),0,w,h);
            for(float l:new float[]{dp(16),w-dp(96)}){fill(c,RED,l,h*.22f,l+dp(80),h*.42f);fill(c,AMBER,l,h*.42f,l+dp(80),h*.62f);fill(c,YELLOW,l,h*.62f,l+dp(80),h*.82f);}
            note(c,RED,w-dp(210),w/2,dp(9),Paint.Align.CENTER);pen(c,BLACK,w-dp(206),w/2,h*.74f,Paint.Align.CENTER);}
        private void drawBlack(Canvas c,float w,float h){fill(c,BLACK,0,0,w,h);fill(c,RED,dp(3),0,dp(9),h);fill(c,CREAM,dp(9),0,dp(12),h);upright(c,"FM",CREAM,dp(13),dp(30),h);
            fill(c,CREAM,dp(52),dp(5),w-dp(66),h-dp(5));p.setStrokeWidth(1);p.setColor(LINE);for(int i=1;i<4;i++)c.drawLine(dp(60),h*(.14f+i*.2f),w-dp(74),h*(.14f+i*.2f),p);
            pen(c,BLACK,w-dp(220),dp(62),h*.64f,Paint.Align.LEFT);note(c,BLACK,dp(76),w-dp(74),h-dp(9),Paint.Align.RIGHT);
            fill(c,CREAM,w-dp(58),0,w-dp(55),h);fill(c,RED,w-dp(50),0,w-dp(14),h);upright(c,number(),CREAM,dp(22),w-dp(32),h);fill(c,CREAM,w-dp(9),0,w-dp(6),h);}
        private void drawRed(Canvas c,float w,float h){fill(c,RED,0,0,w,h);pen(c,CREAM,w-dp(40),w/2,h*.62f,Paint.Align.CENTER);note(c,CREAM,w-dp(40),w/2,h-dp(5),Paint.Align.CENTER);}
        private void drawRuled(Canvas c,float w,float h){fill(c,CREAM,0,0,w,h);for(int side=0;side<2;side++){float l=side==0?0:w-dp(22),m=side==0?dp(22):w-dp(38);fill(c,RED,l,0,l+dp(22),h);fill(c,AMBER,m,0,m+dp(16),h);}
            p.setStrokeWidth(1);p.setColor(LINE);for(int i=1;i<4;i++)c.drawLine(dp(74),h*(.12f+i*.22f),w-dp(48),h*(.12f+i*.22f),p);
            fill(c,BLACK,dp(50),h*.5f,dp(62),h*.5f+dp(12));write(c,"A",bold,CREAM,dp(8),dp(8),dp(12),dp(56),h*.5f+dp(9),Paint.Align.CENTER);write(c,number(),bold,BLACK,dp(9),dp(9),dp(20),dp(50),h*.36f,Paint.Align.LEFT);
            pen(c,BLACK,w-dp(210),dp(78),h*.66f,Paint.Align.LEFT);note(c,BLACK,dp(76),w-dp(50),h-dp(5),Paint.Align.RIGHT);}
        private void drawLines(Canvas c,float w,float h){fill(c,BLACK,0,0,w,h);p.setColor(CREAM);c.drawOval(new RectF(dp(8),dp(5),dp(26),h-dp(5)),p);upright(c,number(),BLACK,dp(11),dp(17),h);fill(c,CREAM,dp(36),0,dp(42),h);fill(c,CREAM,w-dp(42),0,w-dp(36),h);
            fill(c,CREAM,dp(60),dp(4),w-dp(60),h-dp(4));for(int i=0;i<4;i++)fill(c,RED,dp(60),h*(.5f+i*.11f),w-dp(60),h*(.5f+i*.11f)+dp(2));
            pen(c,BLACK,w-dp(210),dp(70),h*.62f,Paint.Align.LEFT);note(c,BLACK,dp(80),w-dp(66),dp(13),Paint.Align.RIGHT);upright(c,"STEREO",CREAM,dp(8),w-dp(18),h);}
        private void drawRedPen(Canvas c,float w,float h){fill(c,RED,0,0,w,h);fill(c,BLACK,0,dp(3),w,dp(5));fill(c,BLACK,0,h-dp(5),w,h-dp(3));p.setTextScaleX(1.15f);write(c,station.group.toUpperCase(Locale.ROOT),bold,BLACK,dp(15),dp(9),dp(120),dp(14),h*.52f,Paint.Align.LEFT);p.setTextScaleX(1);
            write(c,"Radio "+number(),bold,BLACK,dp(9),dp(9),dp(120),dp(14),h*.8f,Paint.Align.LEFT);pen(c,BLACK,w-dp(240),dp(148),h*.62f,Paint.Align.LEFT);note(c,BLACK,dp(76),w-dp(12),h*.8f,Paint.Align.RIGHT);}
        private void drawBands(Canvas c,float w,float h){fill(c,CREAM,0,0,w,h);int[] bands={RED,AMBER,YELLOW};for(int i=0;i<3;i++){fill(c,bands[i],i*dp(18),0,(i+1)*dp(18),h);fill(c,bands[i],w-(i+1)*dp(18),0,w-i*dp(18),h);}
            p.setStrokeWidth(1);p.setColor(LINE);c.drawLine(dp(66),h*.68f,w-dp(66),h*.68f,p);pen(c,BLACK,w-dp(220),dp(68),h*.62f,Paint.Align.LEFT);note(c,BLACK,dp(76),w-dp(66),h-dp(4),Paint.Align.RIGHT);}
        private void drawOnAir(Canvas c,float w,float h){fill(c,RED,0,0,w,h);fill(c,CREAM,dp(46),dp(5),w-dp(46),h-dp(5));for(int i=0;i<4;i++){fill(c,CREAM,dp(10)+i*dp(9),dp(5),dp(12)+i*dp(10),h-dp(5));fill(c,CREAM,w-dp(12)-i*dp(10),dp(5),w-dp(10)-i*dp(9),h-dp(5));}
            p.setTextScaleX(1.15f);write(c,"ON AIR",bold,RED,dp(22),dp(12),dp(112),dp(54),h*.68f,Paint.Align.LEFT);p.setTextScaleX(1);float size=evenSize(station,dp(11));write(c,station.name,font(station),BLACK,size,size*.55f,w-dp(236),dp(180),h*.48f,Paint.Align.LEFT);note(c,BLACK,w-dp(236),dp(180),h-dp(8),Paint.Align.LEFT);}
    }

    private LinearLayout row() { LinearLayout v=new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); return v; }
    private LinearLayout column() { LinearLayout v=new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private TextView label(String s, int size, int color, boolean bold) {
        TextView v=new TextView(this); v.setText(s); v.setTextSize(TypedValue.COMPLEX_UNIT_PX,dp(size)); v.setTextColor(color); v.setIncludeFontPadding(false);
        v.setGravity(Gravity.CENTER_VERTICAL); if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return v;
    }
    private FrameLayout.LayoutParams frameAt(int left,int top,int width,int height) {
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(width),dp(height)); lp.leftMargin=dp(left); lp.topMargin=dp(top); return lp;
    }
    private Button button(String s, int size, int color, View.OnClickListener click) {
        Button b=new Button(this); b.setText(s); b.setTextSize(TypedValue.COMPLEX_UNIT_PX,dp(size)); b.setTextColor(color); b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD); b.setBackground(panel(RAISED,LINE,18)); b.setElevation(dp(8)); b.setOnClickListener(click); return b;
    }
    private GradientDrawable panel(int fill, int stroke, int radius) {
        GradientDrawable g=new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(radius)); g.setStroke(dp(1),stroke); return g;
    }
    /** For lines finer than a whole unit. */
    private float dp(float n) { return n * dp(100) / 100f; }
    private int dp(int n) {
        android.util.DisplayMetrics screen=new android.util.DisplayMetrics();getWindowManager().getDefaultDisplay().getRealMetrics(screen);
        return Math.round(n*Math.min(Math.max(screen.widthPixels,screen.heightPixels)/640f,Math.min(screen.widthPixels,screen.heightPixels)/360f));
    }

    /** A knob of turned metal, moved with a finger; its red mark shows the volume. */
    private final class VolumeKnob extends View {
        private static final float FROM=135f,SWEEP=270f;           // degrees, clockwise from the right
        private static final int DIAL=54;                         // the radius of the modern dial
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        private final int max=Math.max(1,audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC));private float level,finger;private int set=-1;private boolean live;
        VolumeKnob(Context c){super(c);setLayerType(View.LAYER_TYPE_SOFTWARE,null);refresh();}
        private float middle(){return modern?getHeight()-dp(DIAL+GRID):dp(64);}
        private float centre(){return modern?getWidth()-dp(DIAL+GRID):getWidth()/2f;}
        /** Follows the volume keys of the phone. */
        void refresh(){boolean on=radio!=null&&radio.state()==RadioService.State.PLAYING;if(on!=live){live=on;invalidate();}
            int now=audio.getStreamVolume(AudioManager.STREAM_MUSIC);if(now==set)return;set=now;level=now/(float)max;describe();invalidate();}
        private void describe(){setContentDescription("Volume knob, "+Math.round(100f*set/max)+" percent");}
        @Override protected void onDraw(Canvas c){
            if(modern){drawDial(c,centre(),middle(),dp(DIAL));drawBulb(c,(dp(GRID+84)+getWidth())/2f-dp(2),dp(GRID+42-5));return;}      // nothing but the dial
            float x=getWidth()/2f,y=middle(),r=dp(46);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.BUTT);p.setStrokeWidth(dp(1));p.setColor(INK);
            for(int i=0;i<=10;i++){c.save();c.rotate(FROM+SWEEP*i/10,x,y);c.drawLine(x+dp(52),y,x+dp(i%5==0?59:56),y,p);c.restore();}
            p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(22,21,20));p.setShadowLayer(dp(7),dp(1),dp(5),shadow(150,40,30,18));c.drawCircle(x,y,r,p);p.clearShadowLayer();      // the black skirt
            if(black){p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2.6f));p.setColor(Color.rgb(46,46,48));for(int i=0;i<48;i++){c.save();c.rotate(i*7.5f,x,y);c.drawLine(x+r-dp(5),y,x+r-dp(1),y,p);c.restore();}p.setStyle(Paint.Style.FILL);}      // the ribs to grip
            int dull=metal(136,131,124),lit=metal(226,221,212),mid=metal(172,166,157);                                   // the turned metal
            p.setShader(black?new android.graphics.LinearGradient(0,y-r,0,y+r,Color.rgb(48,48,50),Color.rgb(33,33,34),android.graphics.Shader.TileMode.CLAMP):new android.graphics.SweepGradient(x,y,new int[]{mid,dull,mid,lit,mid,dull,mid,lit,mid},null));c.drawCircle(x,y,r-dp(5),p);p.setShader(null);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(shine(120));c.drawCircle(x,y,r-dp(5.5f),p);
            c.save();c.rotate(FROM+SWEEP*level,x,y);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(3));p.setColor(LED);c.drawLine(x+r-dp(18),y,x+r-dp(9),y,p);c.restore();
            p.setStyle(Paint.Style.FILL);p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setColor(INK);p.setTextSize(dp(7));c.drawText("MIN",x-dp(50),y+dp(54),p);c.drawText("MAX",x+dp(50),y+dp(54),p);p.setTextSize(dp(9));c.drawText("VOLUME",x,y+dp(66),p);drawBulb(c,getWidth()-dp(14),dp(8));p.setTextAlign(Paint.Align.LEFT);
        }
        /** The red bulb below the display, lit while a station plays; the modern skin has a flat dot. */
        private void drawBulb(Canvas c,float x,float y){
            p.setStyle(Paint.Style.FILL);p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);
            if(modern){p.setColor(live?LED:Color.rgb(184,184,184));c.drawCircle(x,y,dp(3.6f),p);p.setColor(INK);p.setTextSize(dp(7));c.drawText("LIVE",x,y+dp(12),p);return;}
            p.setColor(Color.rgb(14,14,15));c.drawCircle(x,y,dp(4.2f),p);
            if(live)p.setShadowLayer(dp(5),0,0,Color.rgb(255,50,30));p.setColor(live?Color.rgb(255,52,34):Color.rgb(84,26,21));c.drawCircle(x,y,dp(3),p);p.clearShadowLayer();
            p.setColor(Color.argb(live?210:60,255,214,204));c.drawCircle(x-dp(1),y-dp(1),dp(.9f),p);
            p.setColor(INK);p.setTextSize(dp(7));c.drawText("LIVE",x,y+dp(12),p);
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            int what=e.getActionMasked();if(modern&&what==MotionEvent.ACTION_DOWN&&Math.hypot(e.getX()-centre(),e.getY()-middle())>dp(DIAL+8))return false;      // on the card beside the dial
            if(what!=MotionEvent.ACTION_DOWN&&what!=MotionEvent.ACTION_MOVE)return true;swipeBlocked=true;
            float angle=(float)Math.toDegrees(Math.atan2(e.getY()-middle(),e.getX()-centre()));
            if(what==MotionEvent.ACTION_MOVE){             // turned by as much as the finger went round, so that a touch alone changes nothing
                float by=angle-finger;if(by>180)by-=360;else if(by<-180)by+=360;level=Math.max(0f,Math.min(1f,level+by/SWEEP));int wanted=Math.round(level*max);
                if(wanted!=set){audio.setStreamVolume(AudioManager.STREAM_MUSIC,wanted,0);set=wanted;describe();clicks.play(Clicks.TICK);}
                invalidate();
            }
            finger=angle;return true;
        }
        /** A flat white dial with a ring of dots, black up to the volume, where a red one stands. */
        private void drawDial(Canvas c,float x,float y,float r){
            p.setStyle(Paint.Style.FILL);p.setColor(gap(0,0,0));c.drawCircle(x,y,r,p);p.setColor(CARD);c.drawCircle(x,y,r-dp(.6f),p);
            int dots=36,at=Math.round(level*dots);
            for(int i=0;i<=dots;i++){c.save();c.rotate(FROM+SWEEP*i/dots,x,y);p.setColor(i==at?LED:i<at?INK:Color.rgb(204,204,204));c.drawCircle(x+r-dp(9),y,dp(i==at?3.2f:1.5f),p);c.restore();}
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(Math.max(1,dp(.6f)));p.setColor(Color.rgb(204,204,204));c.drawCircle(x,y,r*.62f,p);p.setStyle(Paint.Style.FILL);
        }
    }

    private String fitText(String value,Paint paint,float max){String s=value==null?"":value;while(s.length()>4&&paint.measureText(s)>max)s=s.substring(0,s.length()-2);return s.equals(value)?s:s+"...";}
    /**
     * The window above the deck with the station, the song and its artist, in glowing pixels, alike for every station. The name of
     * the station is typed in; the song comes in from the right, stands to be read, leaves to the left and comes again.
     */
    private final class SongDisplay extends View {
        private static final int ENTER=0,STAND=1,RUN=2,END=3,LEAVE=4;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        /** What is on the screen, and what follows when it has left: station, place, song, artist. */
        private String[] shown={"","","",""},next=shown;private boolean plain,nextPlain;
        private int phase=LEAVE;private long phaseAt,typedAt,last;
        /** How far both lines are from their place, and how far a long title has run. */
        private float slide=-10000,run;
        SongDisplay(Context c){super(c);setBackground(new WindowDrawable(0).round());}
        void show(){
            NowPlaying now=radio==null?NowPlaying.NOTHING:radio.nowPlaying();Station one=radio==null?null:radio.station();RadioService.State state=radio==null?RadioService.State.STOPPED:radio.state();
            String song,below="";nextPlain=false;
            if(now.isSong()){song=now.title;below=now.artist;}
            else if(!now.programme.isEmpty()){song=now.programme;below="PROGRAMME";}
            else{nextPlain=true;
                if(state==RadioService.State.STOPPED||one==null)song="TAP THE CASSETTE FOR STATIONS  •  SWIPE IT UP FOR THE NEXT";
                else if(state==RadioService.State.PLAYING)song=one.songs?"NO SONG NAME AT THE MOMENT":"THIS STATION SENDS NO SONG NAMES";
                else song=state==RadioService.State.CONNECTING?"TUNING IN":radio.statusText();}
            if(flag!=null)flag.show(one==null?"":one.place);
            next=new String[]{one==null?"MIXTape":one.name,one==null?"":one.group+"  •  "+one.place,song,below};
            if(!next[0].equals(shown[0])){shown=new String[]{next[0],next[1],shown[2],shown[3]};typedAt=android.os.SystemClock.uptimeMillis();}
            if(!next[2].equals(shown[2])||!next[3].equals(shown[3]))go(LEAVE);
            setContentDescription(next[0]+": "+song+(below.isEmpty()?"":", "+below));invalidate();
        }
        private void go(int to){phase=to;phaseAt=android.os.SystemClock.uptimeMillis();}
        /** Moves the text on by the time that has passed; false while it stands still. */
        private boolean move(float w,float over){
            long now=android.os.SystemClock.uptimeMillis(),stood=now-phaseAt;float step=last==0?0:Math.min(60,now-last)/1000f;last=now;
            if(phase==ENTER){slide=Math.max(0,slide-step*dp(620));if(slide==0)go(STAND);}
            else if(phase==STAND){if(stood>=(over>0?1500:9000))go(over>0?RUN:LEAVE);}
            else if(phase==RUN){run=Math.min(over,run+step*dp(60));if(run==over)go(END);}
            else if(phase==END){if(stood>=2000)go(LEAVE);}
            else{slide-=step*dp(620);if(slide<=-w){shown=next;plain=nextPlain;slide=w;run=0;go(ENTER);}}
            return phase!=STAND&&phase!=END;
        }
        /** The smaller writing, which is too small for dots. */
        private void small(float size){p.setTypeface(modern?engraved:pixels);p.setTextSize(dp(modern?size*.7f:size));}
        private void large(float size){p.setTypeface(pixels);p.setTextSize(dp(size));}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),side=dp(modern?28:12),room=w-2*side,dot=dp(1.7f);p.setColor(GLOW);
            small(13);p.setTextAlign(Paint.Align.RIGHT);float far=wide(p,shown[1]);
            int letters=(int)((android.os.SystemClock.uptimeMillis()-typedAt)/45);boolean typing=letters<shown[0].length()+6;if(!typing)write(c,p,shown[1],w-side,dp(20));
            large(18);p.setTextAlign(Paint.Align.LEFT);String name=fit(p,shown[0],room-far-dp(14)),typed=name.substring(0,Math.min(letters,name.length()));write(c,p,typed,side,dp(20.5f));
            if(typing){float at=side+wide(p,typed);c.drawRect(at+dp(1),dp(9),at+dp(7),dp(21),p);}
            p.setAlpha(70);c.drawRect(side,dp(26.5f),w-side,dp(27.1f),p);p.setAlpha(255);
            p.setTextSize(dp(plain?18:27));boolean moving=move(w,wide(p,shown[2])-room);
            p.setTextSize(dp(plain?18:27));float wide=wide(p,shown[2]),x=(wide<=room?(w-wide)/2:side)+Math.round((slide-run)/dot)*dot;      // from dot to dot
            c.save();c.clipRect(side,0,w-side,getHeight());
            if(plain)p.setAlpha(170);p.setShadowLayer(dp(4),0,0,Color.argb(modern?0:170,Color.red(GLOW),Color.green(GLOW),Color.blue(GLOW)));write(c,p,shown[2],x,dp(shown[3].isEmpty()?51:47));p.clearShadowLayer();p.setAlpha(255);
            small(15);p.setTextAlign(Paint.Align.CENTER);write(c,p,fit(p,shown[3],room),w/2+Math.round(slide/dot)*dot,dp(62));c.restore();dim(c,this,p);
            if(moving||typing)postInvalidateOnAnimation();else postInvalidateDelayed(200);
        }
    }
    /** The window of the modern deck in a card of this size; its round ends lie GRID outside the tapes. Below it are the name and the holes. */
    private RectF modernWindow(float wide,float high){return new RectF(dp(36),dp(36),wide-dp(36),high-dp(24)-Dots.HIGH*Math.round(dp(3f))-dp(36));}
    /** The country of the station as a flag in dots on a round display; only in the modern skin, at the right of the song. */
    private final class FlagView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private String country="";
        FlagView(Context c){super(c);setBackground(new WindowDrawable(0).round());}
        void show(String country){if(country.equals(this.country))return;this.country=country;setContentDescription("Country: "+country);invalidate();}
        @Override protected void onDraw(Canvas c){
            float gap=getWidth()*.86f/Flags.SIZE,from=(getWidth()-gap*(Flags.SIZE-1))/2;
            for(int y=0;y<Flags.SIZE;y++)for(int x=0;x<Flags.SIZE;x++){int colour=Flags.inside(x,y)?Flags.dot(country,x,y):0;if(colour==0)continue;p.setColor(colour);c.drawCircle(from+x*gap,from+y*gap,gap*.46f,p);}
        }
    }
    private FlagView flag;

    /** The song display and below it the door of the deck: metal over most of the cassette, with a glass window for its wheels. */
    private final class DeckDoor extends FrameLayout {
        private static final float LEFT=133.5f,TOP=108,WIDE=372.5f,HIGH=118.8f;      // the window of the cassette with its wheels, in 640ths of the width of the cassette
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final RectF door=new RectF(),glass=new RectF();private final android.graphics.Path pill=new android.graphics.Path();private final android.graphics.Rect whole=new android.graphics.Rect();private final GradientDrawable card=flat(36);private float scale;
        DeckDoor(Context c){super(c);setWillNotDraw(false);}
        @Override protected void onMeasure(int widthSpec,int heightSpec){
            int w=MeasureSpec.getSize(widthSpec),h=MeasureSpec.getSize(heightSpec);setMeasuredDimension(w,h);
            if(modern){             // all on the grid; the cassette is as large as the card and shows through the pill
                door.set(dp(GRID),dp(2*GRID+72),w,h-dp(GRID));glass.set(modernWindow(door.width(),door.height()));glass.offset(door.left,door.top);pill.reset();pill.addRoundRect(glass,glass.height()/2,glass.height()/2,android.graphics.Path.Direction.CW);
                getChildAt(0).measure(MeasureSpec.makeMeasureSpec(Math.round(door.width()),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(Math.round(door.height()),MeasureSpec.EXACTLY));getChildAt(1).measure(MeasureSpec.makeMeasureSpec(Math.round(door.width())-dp(72+GRID),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(72),MeasureSpec.EXACTLY));int round=MeasureSpec.makeMeasureSpec(dp(72),MeasureSpec.EXACTLY);getChildAt(2).measure(round,round);return;}
            float top=dp(92),bottom=h-dp(22);
            scale=Math.min((w-dp(82))/424f,(bottom-top-dp(78))/152f);float half=WIDE*scale/2,side=Math.min(w/2f-dp(11),212*(h-dp(181))/152f+dp(30)),x=(w+dp(2))/2f,y=top+(bottom-top-dp(42)-HIGH*scale)/2;door.set(x-side,top,x+side,bottom);glass.set(x-half,y,x+half,y+HIGH*scale);
            int full=Math.round(640*scale);getChildAt(0).measure(MeasureSpec.makeMeasureSpec(full,MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(full*942/1669,MeasureSpec.EXACTLY));
            getChildAt(1).measure(MeasureSpec.makeMeasureSpec(Math.round(door.width()),MeasureSpec.EXACTLY),MeasureSpec.makeMeasureSpec(dp(72),MeasureSpec.EXACTLY));
        }
        @Override protected void onLayout(boolean changed,int l,int t,int r,int b){
            View one=getChildAt(0),song=getChildAt(1);int x=Math.round(modern?door.left:glass.left-LEFT*scale),y=Math.round(modern?door.top:glass.top-TOP*scale);one.layout(x,y,x+one.getMeasuredWidth(),y+one.getMeasuredHeight());
            x=Math.round(door.left);y=dp(modern?GRID:11);song.layout(x,y,x+song.getMeasuredWidth(),y+song.getMeasuredHeight());if(modern){x=Math.round(door.right)-dp(72);getChildAt(2).layout(x,y,x+dp(72),y+dp(72));}
            if(plate==null||plate.getWidth()!=getWidth()||plate.getHeight()!=getHeight())drawPlate();
        }
        /** Only the cassette is cut off by the door; the displays are drawn last. */
        @Override protected boolean drawChild(Canvas c,View child,long time){return child==getChildAt(0)&&super.drawChild(c,child,time);}
        @Override protected void dispatchDraw(Canvas c){
            p.setStyle(Paint.Style.FILL);if(modern){door.round(whole);card.setBounds(whole);card.draw(c);p.setColor(WINDOW);c.drawPath(pill,p);}
            if(!modern){p.setColor(Color.rgb(24,23,21));c.drawRect(glass,p);}
            c.save();if(modern)c.clipPath(pill);else c.clipRect(glass);super.dispatchDraw(c);c.restore();
            c.drawBitmap(plate,0,0,null);for(int i=1;i<getChildCount();i++)super.drawChild(c,getChildAt(i),getDrawingTime());
        }
        /** The metal and the glass, drawn once and kept. */
        private void drawPlate(){
            android.graphics.Shader.TileMode end=android.graphics.Shader.TileMode.CLAMP;android.graphics.Path.Direction way=android.graphics.Path.Direction.CW;
            plate=Bitmap.createBitmap(getWidth(),getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(plate);float line=door.bottom-dp(19);
            if(modern){             // no door, only a flat card; the holes of a loudspeaker below the wheels are on the dots of the name between them
                float dot=Math.round(dp(3f)),wide=(7*(Dots.WIDE+1)-1)*dot,top=door.bottom-dp(24)-Dots.HIGH*dot;p.setTypeface(pixels);p.setTextSize(dot/.07f);p.setTextAlign(Paint.Align.LEFT);p.setColor(INK);
                float left=Math.round(door.centerX()-wide/2);write(c,p,"MIXTAPE",left,top+Dots.HIGH*dot);
                float reach=glass.height()-dp(2*GRID);for(int side=0;side<2;side++){float from=side==0?glass.left+dp(GRID):glass.right-dp(GRID)-reach,to=from+reach;
                    for(int n=(int)Math.ceil((from-left)/dot);left+(n+1)*dot<=to+1;n++)for(int row=0;row<Dots.HIGH;row++)if((n+row&1)==0)c.drawCircle(left+(n+.5f)*dot,Math.round(top)+(row+.5f)*dot,dot*.46f,p);}
                return;}
            p.setShader(new android.graphics.LinearGradient(0,glass.top,0,glass.top+dp(9),Color.argb(150,0,0,0),Color.TRANSPARENT,end));c.drawRect(glass.left,glass.top,glass.right,glass.top+dp(9),p);      // the depth behind the door
            p.setShader(new android.graphics.LinearGradient(glass.left,0,glass.left+dp(6),0,Color.argb(110,0,0,0),Color.TRANSPARENT,end));c.drawRect(glass.left,glass.top,glass.left+dp(6),glass.bottom,p);p.setShader(null);
            c.save();c.clipRect(glass);p.setColor(Color.argb(20,255,255,255));      // light on the glass
            for(float[] beam:new float[][]{{.10f,.26f},{.30f,.35f}}){float a=glass.left+glass.width()*beam[0],b=glass.left+glass.width()*beam[1],lean=glass.height()*.55f;android.graphics.Path light=new android.graphics.Path();light.moveTo(a+lean,glass.top);light.lineTo(b+lean,glass.top);light.lineTo(b,glass.bottom);light.lineTo(a,glass.bottom);light.close();c.drawPath(light,p);}c.restore();
            android.graphics.Path whole=new android.graphics.Path();whole.addRoundRect(door,corner(5),corner(5),way);c.save();c.clipPath(whole,android.graphics.Region.Op.DIFFERENCE);      // its shadow, only beside the door
            p.setColor(gap(90,78,62));p.setShadowLayer(dp(black?8:5),dp(1),dp(black?3:2),shadow(170,50,38,24));c.drawPath(whole,p);p.clearShadowLayer();c.restore();
            android.graphics.Path metal=new android.graphics.Path(),holes=new android.graphics.Path();metal.addRoundRect(door,corner(5),corner(5),way);holes.addRoundRect(glass,dp(6),dp(6),way);metal.op(holes,android.graphics.Path.Op.DIFFERENCE);
            p.setShader(new android.graphics.LinearGradient(door.left,door.top,door.right,door.bottom,black?new int[]{Color.rgb(35,35,36),Color.rgb(35,35,36),Color.rgb(33,33,34),Color.rgb(32,32,33),Color.rgb(30,30,31)}:new int[]{metal(196,191,182),metal(222,217,208),metal(176,171,162),metal(206,201,192),metal(160,155,147)},new float[]{0,.28f,.55f,.78f,1},end));c.drawPath(metal,p);p.setShader(null);
            c.save();c.clipPath(metal);brush(c,door,3,16);c.restore();
            p.setStyle(Paint.Style.STROKE);RectF edge=new RectF();
            edge.set(door);p.setStrokeWidth(dp(1.2f));p.setColor(gap(58,53,47));c.drawRoundRect(edge,corner(5),corner(5),p);edge.inset(dp(1.4f),dp(1.4f));p.setStrokeWidth(dp(1));p.setColor(shine(170));c.drawRoundRect(edge,corner(4.4f),corner(4.4f),p);
            edge.set(glass);edge.inset(-dp(1.6f),-dp(1.6f));p.setStrokeWidth(dp(3.4f));p.setColor(BLACK);p.setShader(new android.graphics.LinearGradient(0,edge.top,0,edge.bottom,gap(24,22,20),metal(74,69,62),end));c.drawRoundRect(edge,dp(7.6f),dp(7.6f),p);p.setShader(null);
            edge.inset(-dp(2),-dp(2));p.setStrokeWidth(dp(.8f));p.setColor(shine(190));c.drawRoundRect(edge,dp(9.6f),dp(9.6f),p);
            p.setStyle(Paint.Style.FILL);float y=glass.centerY();for(float x:new float[]{door.left+dp(15),door.right-dp(15)}){      // the screws that hold the glass
                p.setColor(gap(70,65,58));c.drawCircle(x,y,dp(5.6f),p);p.setShader(new android.graphics.LinearGradient(x-dp(4),y-dp(4),x+dp(4),y+dp(4),metal(236,231,222),metal(118,112,103),end));c.drawCircle(x,y,dp(4.8f),p);p.setShader(null);p.setColor(gap(52,47,41));p.setStrokeWidth(dp(1.4f));c.drawLine(x-dp(3),y+dp(2),x+dp(3),y-dp(2),p);}
            float lip=door.bottom-dp(38);p.setColor(gap(74,68,60));c.drawRect(door.left+dp(1),lip,door.right-dp(1),lip+dp(1),p);p.setColor(shine(190));c.drawRect(door.left+dp(1),lip+dp(1),door.right-dp(1),lip+dp(2),p);      // the lip it is opened by
            if(black)drawPrint(c);
            for(int side=-1;side<2;side+=2)for(int n=0;n<16;n++){float at=door.centerX()+side*(dp(78)+n*dp(7));p.setColor(gap(96,90,81));c.drawRect(at-dp(1),line-dp(9),at+dp(1),line+dp(9),p);p.setColor(shine(200));c.drawRect(at+dp(1),line-dp(9),at+dp(2),line+dp(9),p);}
            drawName(c,line);
        }
        /** What is printed and moulded on the black rubber: names in white and amber, two lines along the front and ribs to grip. */
        private void drawPrint(Canvas c){
            p.setStyle(Paint.Style.FILL);p.setColor(LED);c.drawRect(door.left+dp(14),door.bottom-dp(5.4f),door.right-dp(14),door.bottom-dp(4.2f),p);p.setColor(REDDISH);c.drawRect(door.left+dp(14),door.bottom-dp(3.4f),door.right-dp(14),door.bottom-dp(2.6f),p);
            p.setTypeface(engraved);p.setTextSize(dp(7.5f));p.setLetterSpacing(.16f);p.setTextAlign(Paint.Align.CENTER);p.setColor(INK);
            String title="INTERNET RADIO CASSETTE PLAYER";float y=(door.top+glass.top)/2,half=p.measureText(title)/2+dp(8);c.drawText(title,door.centerX(),y+dp(1),p);
            p.setColor(LED);c.drawRect(glass.left,y-dp(2),door.centerX()-half,y-dp(1.2f),p);c.drawRect(door.centerX()+half,y-dp(2),glass.right,y-dp(1.2f),p);
            y=(glass.bottom+door.bottom-dp(38))/2+dp(4.5f);p.setTextSize(dp(6.5f));p.setLetterSpacing(.1f);p.setTextAlign(Paint.Align.LEFT);p.setColor(INK);c.drawText("10-BAND GRAPHIC EQUALIZER",glass.left,y,p);
            p.setTextAlign(Paint.Align.RIGHT);p.setColor(LED);c.drawText("SONG TITLE DISPLAY",glass.right,y,p);p.setLetterSpacing(0);
            for(int side=-1;side<2;side+=2)for(int n=-5;n<6;n++){if(n==0)continue;      // ribs above and below the screws
                float x=side<0?door.left+dp(28):door.right-dp(28),at=glass.centerY()+n*dp(10.5f);RectF rib=new RectF(x-dp(17),at-dp(2.6f),x+dp(17),at+dp(2.6f));
                p.setColor(Color.rgb(17,17,18));rib.offset(0,dp(1.3f));c.drawRoundRect(rib,dp(2.6f),dp(2.6f),p);rib.offset(0,-dp(1.3f));p.setColor(Color.rgb(47,47,49));c.drawRoundRect(rib,dp(2.6f),dp(2.6f),p);}
        }
        private void drawName(Canvas c,float line){
            p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(12));p.setLetterSpacing(.18f);p.setColor(shine(170));c.drawText("MIXTAPE",door.centerX(),line+dp(5.2f),p);p.setColor(INK);c.drawText("MIXTAPE",door.centerX(),line+dp(4.4f),p);p.setLetterSpacing(0);
        }
    }


    /** The fine lines of brushed metal, along its length. */
    private void brush(Canvas c,RectF area,int lines,int strength){
        if(black||modern){             // rubber or matte paint: a fine even grain without a direction
            java.util.Random grain=new java.util.Random(7);int[] dots=new int[128*128];for(int i=0;i<dots.length;i++){int light=grain.nextInt(2)*255;dots[i]=Color.argb(grain.nextInt(11),light,light,light);}
            Paint soft=new Paint();soft.setShader(new android.graphics.BitmapShader(Bitmap.createBitmap(dots,128,128,Bitmap.Config.ARGB_8888),android.graphics.Shader.TileMode.REPEAT,android.graphics.Shader.TileMode.REPEAT));c.drawRect(area,soft);return;
        }
        Paint p=new Paint();p.setStrokeWidth(1);java.util.Random grain=new java.util.Random(7);
        for(float y=area.top;y<area.bottom;y+=1)for(int n=0;n<lines;n++){int light=grain.nextInt(2)*255;p.setColor(Color.argb(5+grain.nextInt(strength),light,light,light));float at=area.left+grain.nextFloat()*area.width(),half=area.width()*(.08f+.25f*grain.nextFloat());c.drawLine(at-half,y,at+half,y,p);}
    }
    /** The plate of brushed champagne metal behind the whole window, or the screws in the corners of a screen. */
    private final class FrontPlate extends android.graphics.drawable.ColorDrawable {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final boolean screws;private Bitmap metal;
        FrontPlate(boolean screws){this.screws=screws;}
        @Override public void draw(Canvas c){
            float w=getBounds().width(),h=getBounds().height();
            if(!screws&&modern){p.setColor(Color.rgb(226,226,226));c.drawRect(getBounds(),p);return;}
            if(modern)return;            // and no screws
            if(!screws){
                if(metal==null||metal.getWidth()!=(int)w||metal.getHeight()!=(int)h){      // drawn once and kept
                    if(w<1||h<1)return;metal=Bitmap.createBitmap((int)w,(int)h,Bitmap.Config.ARGB_8888);Canvas m=new Canvas(metal);
                    p.setShader(new android.graphics.LinearGradient(0,0,w,h*.6f,new int[]{metal(196,183,161),metal(228,218,200),metal(190,177,155),metal(222,211,192),metal(182,168,146)},new float[]{0,.22f,.5f,.76f,1},android.graphics.Shader.TileMode.CLAMP));m.drawRect(0,0,w,h,p);
                    p.setShader(new android.graphics.LinearGradient(0,0,0,h,new int[]{shine(60),Color.TRANSPARENT,shadow(46,50,36,20)},null,android.graphics.Shader.TileMode.CLAMP));m.drawRect(0,0,w,h,p);p.setShader(null);
                    brush(m,new RectF(0,0,w,h),4,14);}
                c.drawBitmap(metal,getBounds().left,getBounds().top,null);return;}
            float in=dp(5.5f);for(float x:new float[]{in,w-in})for(float y:new float[]{in,h-in}){
                p.setColor(gap(52,47,41));c.drawCircle(x,y,dp(3.7f),p);p.setShader(new android.graphics.LinearGradient(x-dp(4),y-dp(4),x+dp(4),y+dp(4),metal(206,198,184),metal(92,85,76),android.graphics.Shader.TileMode.CLAMP));c.drawCircle(x,y,dp(3f),p);p.setShader(null);
                p.setColor(gap(40,36,32));p.setStrokeWidth(dp(1));c.drawLine(x-dp(1.6f),y-dp(.8f),x+dp(1.6f),y+dp(.8f),p);c.drawLine(x+dp(.8f),y-dp(1.6f),x-dp(.8f),y+dp(1.6f),p);
            }
        }
        @Override public int getOpacity(){return screws?android.graphics.PixelFormat.TRANSLUCENT:android.graphics.PixelFormat.OPAQUE;}
    }
    /** A dark window let into the plate, behind a bevelled black frame. */
    private final class WindowDrawable extends android.graphics.drawable.ColorDrawable {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final float inset;private boolean pill;
        WindowDrawable(float inset){this.inset=inset;}
        /** In the modern skin with round ends, or a circle where it is as wide as high. */
        WindowDrawable round(){pill=true;return this;}
        @Override public void draw(Canvas c){
            RectF r=new RectF(getBounds());r.inset(inset,inset);if(modern){float ends=pill?r.height()/2:dp(36);p.setColor(WINDOW);c.drawRoundRect(r,ends,ends,p);return;}
            p.setColor(shine(150));c.drawRoundRect(new RectF(r.left,r.top,r.right+dp(1),r.bottom+dp(1)),corner(4),corner(4),p);      // the light on its lower edge
            r.right-=dp(.5f);r.bottom-=dp(.5f);p.setColor(BLACK);p.setShader(new android.graphics.LinearGradient(0,r.top,0,r.bottom,gap(30,28,26),look(Color.rgb(92,86,78),Color.rgb(22,22,23),Color.rgb(44,40,38)),android.graphics.Shader.TileMode.CLAMP));c.drawRoundRect(r,corner(4),corner(4),p);p.setShader(null);
            r.inset(dp(3),dp(3));p.setColor(WINDOW);c.drawRoundRect(r,corner(2),corner(2),p);
            p.setShader(new android.graphics.LinearGradient(0,r.top,0,r.top+dp(12),Color.argb(black?60:190,0,0,0),Color.TRANSPARENT,android.graphics.Shader.TileMode.CLAMP));c.save();c.clipRect(r.left,r.top,r.right,r.top+dp(12));c.drawRoundRect(r,corner(2),corner(2),p);c.restore();p.setShader(null);
        }
        @Override public int getOpacity(){return android.graphics.PixelFormat.TRANSLUCENT;}
    }

    /**
     * A needle meter with the state of the stream below its scale. LibVLC hands out no sound level, so the needle only plays along:
     * it swings by chance while a station is heard, as high as the volume allows, and rests otherwise.
     */
    private final class NeedleMeter extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final java.util.Random chance=new java.util.Random();
        private boolean live;private float at,aim;private long last,next;
        NeedleMeter(Context c){super(c);setBackground(new WindowDrawable(0).round());}
        void show(String state,boolean live){this.live=live;setContentDescription(state);invalidate();}
        /** The angle from upright for a place on the scale, 0 to 1. */
        private float angle(float part){return -44+88*part;}
        @Override protected void onDraw(Canvas c){
            long now=android.os.SystemClock.uptimeMillis();float step=last==0?0:Math.min(.1f,(now-last)/1000f);last=now;
            if(!live)aim=0;else if(now>=next){next=now+70+chance.nextInt(110);aim=(volume==null?1:.35f+.65f*volume.level)*(.38f+.5f*chance.nextFloat());if(volume!=null&&volume.level==0)aim=0;}
            at+=(aim-at)*Math.min(1,step*(aim>at?14:6));
            float x=getWidth()/2f,y=dp(107),r=dp(80);
            if(black||modern){if(modern)drawWave(c,now);else drawBars(c);if(live||at>.004f)postInvalidateDelayed(50);else last=0;return;}
            p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.BUTT);p.setStrokeWidth(dp(1.2f));RectF round=new RectF(x-r,y-r,x+r,y+r);
            p.setColor(CREAM);c.drawArc(round,-90+angle(0),88*.75f,false,p);p.setColor(Color.rgb(226,62,40));c.drawArc(round,-90+angle(.75f),88*.25f,false,p);
            String[] marks={"-20","-10","-5","0","+3"};p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(7));
            for(int i=0;i<=16;i++){c.save();c.rotate(angle(i/16f),x,y);p.setStyle(Paint.Style.STROKE);p.setColor(i>=12?Color.rgb(226,62,40):CREAM);c.drawLine(x,y-r,x,y-r-dp(i%4==0?6:3),p);
                if(i%4==0){p.setStyle(Paint.Style.FILL);c.drawText(marks[i/4],x,y-r-dp(8),p);}c.restore();}
            c.save();c.clipRect(0,0,getWidth(),getHeight()-dp(3.5f));c.rotate(angle(at),x,y);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1.4f));p.setColor(Color.rgb(250,244,232));c.drawLine(x,y,x,y-r-dp(3),p);c.restore();
            if(live||at>.004f)postInvalidateOnAnimation();else last=0;
        }
        /** The modern skin has a sound wave of dots, as much a decoration as the needle. */
        private void drawWave(Canvas c,long now){
            float x=getWidth()/2f,y=getHeight()/2f,gap=y*.12f,edge=y*.84f;int half=(int)((x-y*.2f)/gap);p.setStyle(Paint.Style.FILL);long beat=now/110;
            for(int n=-half;n<=half;n++){
                double wave=.35+.65*Math.abs(Math.sin(n*1.9+beat*2.4)*Math.cos(n*.7-beat*1.3));int high=(int)Math.round(at*wave*(1-Math.abs(n)/(half*2.3))*8);
                for(int dot=-high;dot<=high;dot++){if(Math.hypot(Math.max(0,Math.abs(n)*gap-(x-y)),dot*gap)>edge)continue;p.setColor(mix(GLOW,WINDOW,at<=.02f?.6f:Math.min(.65f,Math.abs(dot)*.09f)));c.drawCircle(x+n*gap,y+dot*gap,gap*.34f,p);}}
        }
        /** The dark skin has a level meter of bars on its liquid crystal in place of the needle. */
        private void drawBars(Canvas c){
            float w=getWidth(),top=dp(18),row=dp(4.4f),broad=dp(17),x=w/2;p.setStyle(Paint.Style.FILL);p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(7));p.setColor(GLOW);
            c.drawText("LEFT",x-dp(28),dp(14),p);c.drawText("RIGHT",x+dp(28),dp(14),p);p.setTextSize(dp(6));c.drawText("MAX",x,top+dp(4),p);c.drawText("MIN",x,top+10*row,p);
            for(int side=-1;side<2;side+=2)for(int bar=0;bar<2;bar++){
                float left=x+side*dp(28)+(bar==0?-broad-dp(1):dp(1)),level=at*(side<0?bar==0?1:.88f:bar==0?.94f:.82f);
                for(int n=0;n<10;n++){p.setColor(mix(GLOW,WINDOW,n<Math.round(level*10)?0:.88f));c.drawRect(left,top+(9-n)*row,left+broad,top+(10-n)*row-dp(1.2f),p);}}
            drawSigns(c,w);dim(c,this,p);
        }
        private void sign(boolean lit){p.setColor(mix(GLOW,WINDOW,lit?0:.88f));}
        /** The small signs of the display at both sides of the bars; those that do not apply are left faint. */
        private void drawSigns(Canvas c,float w){
            boolean on=radio!=null&&radio.wanted();Station one=radio==null?null:radio.station();float x=dp(23),y=dp(21);
            sign(true);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));c.drawRoundRect(new RectF(x-dp(11),y-dp(7),x+dp(11),y+dp(7)),dp(2),dp(2),p);      // a cassette with wheels that turn
            float turn=live?android.os.SystemClock.uptimeMillis()%4800*.075f:0;for(int side=-1;side<2;side+=2){float at=x+side*dp(5);c.drawCircle(at,y,dp(3),p);c.save();c.rotate(-turn,at,y);for(int i=0;i<3;i++){c.drawLine(at,y,at,y-dp(3),p);c.rotate(120,at,y);}c.restore();}
            p.setStyle(Paint.Style.FILL);sign(on);android.graphics.Path arrow=new android.graphics.Path();arrow.moveTo(x-dp(9),dp(34));arrow.lineTo(x-dp(1),dp(38.5f));arrow.lineTo(x-dp(9),dp(43));arrow.close();c.drawPath(arrow,p);      // play and stop
            sign(!on);c.drawRect(x+dp(2),dp(35),x+dp(9),dp(42),p);
            sign(one!=null&&one.songs);p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(5.5f));c.drawText("TITLES",x,dp(58),p);
            x=w-dp(20.5f);sign(radio!=null&&radio.stereo());c.drawText("STEREO",x,dp(19),p);
            sign(eqEnabled);c.drawRoundRect(new RectF(x-dp(12.5f),dp(25),x+dp(12.5f),dp(34.5f)),dp(1.5f),dp(1.5f),p);p.setColor(WINDOW);p.setTextSize(dp(5));c.drawText(eqEnabled?eqProfile.replace("CUSTOM ","CUST "):"EQ OFF",x,dp(31.6f),p);
            sign(true);p.setTextSize(dp(16));write(c,p,one==null?"--":String.format(Locale.US,"%02d",radio.placeInGroup(one)+1),x,dp(58));      // its place in the group
        }
    }

    /** The black well that the keys stand in, with their names engraved above it; the modern keys stand on the plate. */
    private final class KeyBlock extends LinearLayout {
        KeyBlock(Context c){super(c);if(modern)setPadding(0,dp(18),0,0);else setPadding(dp(3),dp(18),dp(3),dp(3));setWillNotDraw(false);}
        PianoKey add(PianoKey key){LinearLayout.LayoutParams place=new LinearLayout.LayoutParams(0,-1,1f);if(modern)place.leftMargin=place.rightMargin=dp(2);else place.leftMargin=place.rightMargin=dp(1);addView(key,place);return key;}
        @Override protected void onDraw(Canvas c){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(Color.rgb(20,19,18));if(!modern)c.drawRoundRect(new RectF(0,dp(15),getWidth(),getHeight()),dp(2),dp(2),p);
            p.setColor(INK);p.setTypeface(engraved);p.setTextSize(dp(modern?7:7.5f));p.setTextAlign(Paint.Align.CENTER);for(int i=0;i<getChildCount();i++){View key=getChildAt(i);c.drawText(((PianoKey)key).name,(key.getLeft()+key.getRight())/2f,dp(9),p);}
        }
    }
    /** A metal key of a tape deck; it goes down while it is pressed or active. */
    private final class PianoKey extends View {
        static final int PLAY=0,STOP=1,SLIDERS=2,LIST=3;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final int sign;final String name;
        PianoKey(Context c,int sign,String name,OnClickListener click){super(c);this.sign=sign;this.name=name;setContentDescription(name);setOnClickListener(click);setSoundEffectsEnabled(false);}
        /** Clicks as it goes down and comes up. */
        @Override public boolean onTouchEvent(MotionEvent e){int what=e.getActionMasked();if(what==MotionEvent.ACTION_DOWN)clicks.play(Clicks.DOWN);else if(what==MotionEvent.ACTION_UP)clicks.play(Clicks.UP);return super.onTouchEvent(e);}
        @Override protected void drawableStateChanged(){super.drawableStateChanged();invalidate();}
        @Override protected void onDraw(Canvas c){
            boolean down=isPressed()||isActivated();float w=getWidth(),h=getHeight(),lip=dp(down?4:10),top=dp(down?3:0),x=w/2,y=(top+h-lip)/2;
            if(modern){                // a flat white circle, black while it is down and red for PLAY
                top=lip=0;y=h/2;float round=Math.min(w,h)/2;p.setStyle(Paint.Style.FILL);p.setColor(gap(0,0,0));c.drawCircle(x,y,round,p);
                p.setColor(down?INK:CARD);c.drawCircle(x,y,round-dp(.6f),p);c.scale(.94f,.94f,x,y);      // the sign in it
            }else{
            p.setStyle(Paint.Style.FILL);p.setShader(new android.graphics.LinearGradient(0,top,0,h-lip,black?(down?Color.rgb(33,33,34):Color.rgb(56,56,58)):down?metal(134,130,124):metal(188,184,177),black?(down?Color.rgb(29,29,30):Color.rgb(41,41,43)):down?metal(116,112,106):metal(152,148,141),android.graphics.Shader.TileMode.CLAMP));c.drawRoundRect(new RectF(0,top,w,h),corner(2),corner(2),p);
            p.setShader(new android.graphics.LinearGradient(0,h-lip,0,h,metal(122,118,112),metal(66,63,59),android.graphics.Shader.TileMode.CLAMP));if(!black)c.drawRect(0,h-lip,w,h,p);p.setShader(null);      // its front edge
            p.setColor(shine(down?60:150));if(!black){c.drawRect(dp(1),top,w-dp(1),top+dp(1),p);c.drawRect(0,h-lip,w,h-lip+dp(.7f),p);}}
            if(black){             // a raised pad of rubber, with a bump to feel PLAY by
                p.setColor(down?Color.rgb(35,35,36):Color.rgb(58,58,60));c.drawRoundRect(new RectF(dp(4),top+dp(4),w-dp(4),h-dp(5)),dp(6),dp(6),p);p.setColor(down?Color.rgb(31,31,32):Color.rgb(47,47,49));c.drawRoundRect(new RectF(dp(4),top+dp(5.2f),w-dp(4),h-dp(5)),dp(6),dp(6),p);
                if(sign==PLAY){p.setColor(Color.rgb(20,20,21));c.drawCircle(x,h-dp(12)+dp(.8f),dp(2.2f),p);p.setColor(down?Color.rgb(52,52,54):Color.rgb(74,74,76));c.drawCircle(x,h-dp(12),dp(2),p);}}
            p.setColor(black&&sign==STOP?REDDISH:sign==PLAY&&(black||!modern&&isActivated())?LED:look(Color.rgb(48,44,40),INK,!down?INK:sign==PLAY?LED:CARD));
            if(sign==PLAY){android.graphics.Path arrow=new android.graphics.Path();arrow.moveTo(x-dp(7),y-dp(8));arrow.lineTo(x+dp(9),y);arrow.lineTo(x-dp(7),y+dp(8));arrow.close();c.drawPath(arrow,p);}
            else if(sign==STOP)c.drawRect(x-dp(7),y-dp(7),x+dp(7),y+dp(7),p);
            else if(sign==LIST)for(int i=-1;i<2;i++){c.drawRect(x-dp(9),y+i*dp(7)-dp(1.5f),x-dp(6),y+i*dp(7)+dp(1.5f),p);c.drawRect(x-dp(4),y+i*dp(7)-dp(1.5f),x+dp(9),y+i*dp(7)+dp(1.5f),p);}
            else for(int i=0;i<3;i++){float at=x+(i-1)*dp(8);c.drawRect(at-dp(1),y-dp(9),at+dp(1),y+dp(9),p);float knob=y+dp(new int[]{-3,4,-1}[i]);c.drawRect(at-dp(3),knob-dp(2),at+dp(3),knob+dp(2),p);}
        }
    }

    /** The two wheels of the cassette picture, which turn while a station is heard and stand still otherwise. */
    private final class ReelsView extends View {
        private static final float RADIUS=137f,LEFT=532f,RIGHT=1132.5f,MIDDLE=447.5f;   // in the picture's own pixels
        private static final float DEGREES_PER_SECOND=75f;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);private final Bitmap picture;private final Bitmap[] wheels=new Bitmap[2];private long last;
        ReelsView(Context c,Bitmap picture){super(c);this.picture=picture;setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);}
        @Override protected void onSizeChanged(int w,int h,int oldW,int oldH){
            if(picture==null||w==0||h==0)return;
            float sx=w/(float)picture.getWidth(),sy=h/(float)picture.getHeight();int size=Math.round(2*RADIUS*sx);
            for(int i=0;i<2;i++){float x=i==0?LEFT:RIGHT;wheels[i]=Bitmap.createBitmap(size,size,Bitmap.Config.ARGB_8888);Canvas c=new Canvas(wheels[i]);
                android.graphics.Matrix place=new android.graphics.Matrix();place.setScale(sx,sy);place.postTranslate(size/2f-x*sx,size/2f-MIDDLE*sy);
                android.graphics.BitmapShader shader=new android.graphics.BitmapShader(picture,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP);shader.setLocalMatrix(place);
                p.setShader(shader);c.drawCircle(size/2f,size/2f,size/2f,p);p.setShader(null);}
        }
        /** The wheels of the modern skin, drawn flat: a ring with six teeth in the middle of each tape. */
        private void drawFlat(Canvas c){
            RectF window=modernWindow(getWidth(),getHeight());float y=window.centerY(),end=window.height()/2,one=(end-dp(GRID))/52;      // a tape has a radius of 52 of these
            for(int i=0;i<2;i++){c.save();c.translate(i==0?window.left+end:window.right-end,y);c.scale(one,one);c.rotate(-turned);
                p.setStyle(Paint.Style.STROKE);p.setColor(Color.rgb(236,236,236));p.setStrokeWidth(10);c.drawCircle(0,0,33,p);
                p.setStyle(Paint.Style.FILL);for(int tooth=0;tooth<6;tooth++){c.drawRect(-3.6f,-29,3.6f,-21,p);c.rotate(60);}
                if(i==1){p.setStyle(Paint.Style.STROKE);p.setColor(LED);p.setStrokeWidth(3.4f);RectF round=new RectF(-45,-45,45,45);c.drawArc(round,0,95,false,p);c.drawArc(round,190,20,false,p);p.setStyle(Paint.Style.FILL);}
                c.restore();}
        }
        @Override protected void onDraw(Canvas c){
            if(wheels[0]==null&&!modern)return;
            boolean turning=radio!=null&&radio.state()==RadioService.State.PLAYING;long now=android.os.SystemClock.uptimeMillis();
            if(turning&&last>0)turned=(turned+Math.min(100,now-last)*DEGREES_PER_SECOND/1000f)%360f;last=turning?now:0;
            if(modern){drawFlat(c);if(turning)postInvalidateOnAnimation();return;}
            float sx=getWidth()/(float)picture.getWidth(),y=MIDDLE*getHeight()/picture.getHeight();
            for(int i=0;i<2;i++){float x=(i==0?LEFT:RIGHT)*sx,half=wheels[i].getWidth()/2f;c.save();c.rotate(-turned,x,y);c.drawBitmap(wheels[i],x-half,y-half,p);c.restore();}
            if(turning)postInvalidateOnAnimation();
        }
    }

    /** One colour with some of another in it, from 0 to 1. */
    private static int mix(int colour,int other,float part){return Color.rgb(Math.round(Color.red(colour)*(1-part)+Color.red(other)*part),Math.round(Color.green(colour)*(1-part)+Color.green(other)*part),Math.round(Color.blue(colour)*(1-part)+Color.blue(other)*part));}

    /** The photographed cassette in dark grey, with the card of the station on it. Drawn in 640ths of its width. */
    private final class CassetteView extends View {
        private static final float LEFT=204,RIGHT=434.5f,MIDDLE=171.5f;    // the wheels
        private final Bitmap picture;
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private boolean clear;private Station station;private int card=Color.WHITE,design;
        CassetteView(Context c){super(c);if(photo==null)try(InputStream in=getAssets().open("images/cassette_blank_canvas.png")){photo=BitmapFactory.decodeStream(in);}catch(java.io.IOException missing){}picture=photo;}
        /** Puts in the cassette of the station. */
        void show(){Station one=radio==null?null:radio.station();station=one;card=one==null?CREAM:one.colour;design=one==null?2:Math.max(0,radio.placeInGroup(one))%7;clear=one!=null&&one.clear;setContentDescription("Cassette, opens the stations; swipe for the next one");invalidate();}
        /** 1/640 of the picture's width, so that the writing grows and shrinks with it. */
        private float u(float n){return n*getWidth()/640f;}
        /** The modern skin shows only the tapes and between them the scale in dots, without the photo. */
        private void drawFlat(Canvas c){
            RectF window=modernWindow(getWidth(),getHeight());float y=window.centerY(),end=window.height()/2,gap=dp(8),from=window.centerX()-8*gap,row=y+dp(12);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(34,34,34));c.drawCircle(window.left+end,y,end-dp(GRID),p);c.drawCircle(window.right-end,y,end-dp(GRID),p);
            for(int i=0;i<=16;i++){int high=i%8==0?4:i%4==0?2:1;p.setColor(i%4==0?GLOW:Color.rgb(140,140,140));for(int n=0;n<high;n++)c.drawCircle(from+i*gap,row-n*dp(4),dp(1.3f),p);}
            p.setColor(GLOW);p.setTypeface(pixels);p.setTextSize(dp(18));p.setTextAlign(Paint.Align.CENTER);for(int i=0;i<3;i++)write(c,p,new String[]{"100","50","0"}[i],from+8*gap*i,row-dp(20));
        }
        @Override protected void onDraw(Canvas c){float w=getWidth();if(modern){drawFlat(c);return;}
            String wanted=(station==null?"":station.url)+" "+getWidth()+" "+getHeight();if(!wanted.equals(bodyOf)){bodyOf=wanted;drawBody();}
            c.drawBitmap(body,0,0,null);p.setStyle(Paint.Style.FILL);
        }
        private void drawBody(){
            body=Bitmap.createBitmap(getWidth(),getHeight(),Bitmap.Config.ARGB_8888);Canvas c=new Canvas(body);c.scale(getWidth()/640f,getWidth()/640f);
            Paint q=new Paint(Paint.ANTI_ALIAS_FLAG|Paint.FILTER_BITMAP_FLAG);
            android.graphics.Path shell=round(24,16,616,344,15);shell.op(round(19,235,621,305.5f,3),android.graphics.Path.Op.UNION);      // the photo without its background
            q.setColor(clear?Color.rgb(44,43,42):BLACK);q.setShadowLayer(px(6),0,px(3),BLACK);c.drawPath(shell,q);q.clearShadowLayer();
            if(clear)drawInside(c,shell);
            if(picture!=null){
                android.graphics.BitmapShader photo=new android.graphics.BitmapShader(picture,android.graphics.Shader.TileMode.CLAMP,android.graphics.Shader.TileMode.CLAMP);
                android.graphics.Matrix fit=new android.graphics.Matrix();fit.setScale(640f/picture.getWidth(),640f/picture.getWidth());photo.setLocalMatrix(fit);
                float t=.31f;q.setColor(clear?Color.argb(120,255,255,255):Color.WHITE);q.setShader(photo);              // its light and dark, as a warm dark grey
                q.setColorFilter(new android.graphics.ColorMatrixColorFilter(new float[]{t*.299f,t*.587f,t*.114f,0,0, t*.29f,t*.57f,t*.11f,0,0, t*.28f,t*.55f,t*.105f,0,0, 0,0,0,1,0}));
                c.drawPath(shell,q);q.setColorFilter(null);q.setColor(Color.WHITE);c.drawPath(round(134,108.5f,505.5f,226.3f,6),q);      // the window and the screws keep their own colours
                for(float x:new float[]{39.7f,600})for(float y:new float[]{32,328})c.drawCircle(x,y,10.5f,q);q.setShader(null);
            }
            q.setStyle(Paint.Style.STROKE);q.setStrokeWidth(.8f);q.setColor(clear?Color.rgb(150,150,154):Color.rgb(92,92,97));c.drawPath(shell,q);
            q.setStyle(Paint.Style.FILL);
            drawCard(c,q);
        }
        /** The flat sticker round the window in the colour of the station; the door leaves only a rim of it to be seen. */
        private void drawCard(Canvas c,Paint q){
            android.graphics.Path paper=shape(73,36,569,36,598,65,598,241,569,270,73,270,44,241,44,65);paper.op(round(125,99,515,235.5f,8),android.graphics.Path.Op.DIFFERENCE);int tint=mix(card,Color.WHITE,.35f);
            q.setStyle(Paint.Style.FILL);q.setColor(design%3==1?CREAM:card);c.drawPath(paper,q);c.save();c.clipPath(paper);
            if(design%3==1){q.setColor(card);c.drawRect(44,120,598,146,q);q.setColor(tint);c.drawRect(44,150,598,176,q);q.setColor(mix(card,Color.WHITE,.65f));c.drawRect(44,180,598,206,q);}
            else if(design%3==2){q.setColor(tint);c.drawRect(44,167,598,270,q);}
            c.restore();
        }
        /** Shadows are not scaled with the canvas, so they are given in pixels. */
        private float px(float n){return u(n);}
        private android.graphics.Path round(float l,float t,float r,float b,float corner){android.graphics.Path path=new android.graphics.Path();path.addRoundRect(new RectF(l,t,r,b),corner,corner,android.graphics.Path.Direction.CW);return path;}
        /** Straight lines from corner to corner. */
        private android.graphics.Path shape(float... corners){android.graphics.Path path=new android.graphics.Path();path.moveTo(corners[0],corners[1]);for(int i=2;i<corners.length;i+=2)path.lineTo(corners[i],corners[i+1]);path.close();return path;}
        /** What is seen through a transparent case: the wound tape, its way along the bottom and the two rollers. */
        private void drawInside(Canvas c,android.graphics.Path shell){
            Paint q=new Paint(Paint.ANTI_ALIAS_FLAG);c.save();c.clipPath(shell);float[] x={LEFT,RIGHT},wound={115,81};
            for(int i=0;i<2;i++){q.setStyle(Paint.Style.FILL);q.setColor(Color.rgb(58,40,32));c.drawCircle(x[i],MIDDLE,wound[i],q);q.setStyle(Paint.Style.STROKE);q.setStrokeWidth(.4f);q.setColor(Color.rgb(92,68,56));for(float r=62;r<wound[i];r+=3.5f)c.drawCircle(x[i],MIDDLE,r,q);}
            q.setStrokeWidth(1.5f);q.setColor(Color.rgb(110,80,64));c.drawLine(LEFT-115,MIDDLE,63,308,q);c.drawLine(66,323,574,323,q);c.drawLine(RIGHT+81,MIDDLE,577,308,q);q.setStyle(Paint.Style.FILL);
            for(float at:new float[]{66,574}){q.setColor(Color.rgb(215,215,218));c.drawCircle(at,310,13,q);q.setColor(Color.rgb(70,70,74));c.drawCircle(at,310,4.6f,q);}
            c.restore();
        }
        @Override public void onInitializeAccessibilityNodeInfo(android.view.accessibility.AccessibilityNodeInfo info){super.onInitializeAccessibilityNodeInfo(info);info.setScrollable(true);info.addAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD);info.addAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD);}
        @Override public boolean performAccessibilityAction(int action,Bundle arguments){
            if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_FORWARD){changeCassette(1);return true;}
            if(action==android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD){changeCassette(-1);return true;}
            return super.performAccessibilityAction(action,arguments);
        }
    }

    /** A small metal lever in a black slot, up while it is on, with its name above it. */
    private final class PlateSwitch extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final String name;private final boolean on;private final float place;private float slot=23;
        /** The switch of the skins, with a place for each. */
        PlateSwitch(Context c,String name,float place,OnClickListener click){super(c);this.name=name;this.place=place;on=false;slot=39;setContentDescription("Skin: "+name);setOnClickListener(click);setSoundEffectsEnabled(false);}
        PlateSwitch(Context c,String name,boolean on,OnClickListener click){super(c);this.name=name;this.on=on;place=on?0:1;setSelected(on);setContentDescription(name);setOnClickListener(click);setSoundEffectsEnabled(false);}
        /** The switch of the sound cleaner, with a place for each strength. */
        PlateSwitch(Context c,int strength,OnClickListener click){super(c);name=Cleaner.NAMES[strength];on=strength!=Cleaner.OFF;place=1-strength/2f;setSelected(on);setContentDescription("Sound cleaner: "+name);setOnClickListener(click);setSoundEffectsEnabled(false);}
        /** Clicks as it goes down and comes up. */
        @Override public boolean onTouchEvent(MotionEvent e){int what=e.getActionMasked();if(what==MotionEvent.ACTION_DOWN)clicks.play(Clicks.DOWN);else if(what==MotionEvent.ACTION_UP)clicks.play(Clicks.UP);return super.onTouchEvent(e);}
        @Override protected void onDraw(Canvas c){
            float x=getWidth()/2f,top=dp(17),h=dp(slot),lever=top+dp(2)+(h-dp(15))*place;p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(7.5f));p.setColor(on?LED:INK);c.drawText(name,x,dp(11),p);
            if(modern){
                p.setColor(on?LED:slot>30?INK:Color.rgb(172,172,172));c.drawRoundRect(new RectF(x-dp(7),top,x+dp(7),top+h),dp(7),dp(7),p);p.setColor(CARD);c.drawCircle(x,lever+dp(5.5f),dp(5.2f),p);return;}
            p.setColor(shine(150));c.drawRoundRect(new RectF(x-dp(7),top,x+dp(8),top+h+dp(1)),dp(2),dp(2),p);p.setColor(Color.rgb(24,22,20));c.drawRoundRect(new RectF(x-dp(7.5f),top,x+dp(7.5f),top+h),dp(2),dp(2),p);
            p.setShader(new android.graphics.LinearGradient(0,lever,0,lever+dp(11),black?new int[]{Color.rgb(84,84,87),Color.rgb(76,76,79),Color.rgb(66,66,68)}:new int[]{Color.rgb(232,226,216),Color.rgb(160,154,145),Color.rgb(84,79,73)},null,android.graphics.Shader.TileMode.CLAMP));c.drawRoundRect(new RectF(x-dp(5.5f),lever,x+dp(5.5f),lever+dp(11)),dp(1.5f),dp(1.5f),p);p.setShader(null);
        }
    }
    /** The ten faders of the equalizer, on the plate itself. The slot is lit from zero to the cap. */
    private final class FaderBank extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private int active=-1,tapped=-1;private long tappedAt;private float held;
        FaderBank(Context c){
            super(c);GradientDrawable line=new GradientDrawable();line.setColor(Color.TRANSPARENT);line.setCornerRadius(dp(4));line.setStroke(Math.max(1,dp(1)),MUTED);setBackground(modern?flat(36):line);
            setContentDescription(activeCustom>=0?"Ten faders of your own equalizer":"The faders of a preset. Choose a custom slot to move them.");
        }
        private float top(){return dp(42);}
        private float bottom(){return getHeight()-dp(36);}
        private float left(){return dp(44);}
        private float column(){return (getWidth()-2*left())/curve.length;}
        private float place(float gain){return top()+(12f-Math.max(-12f,Math.min(12f,gain)))/24f*(bottom()-top());}
        @Override protected void onDraw(Canvas c){
            float w=getWidth(),column=column(),zero=place(0);p.setStyle(Paint.Style.FILL);p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);
            for(int mark=12;mark>=-12;mark-=6){float y=place(mark);String text=mark==0?"0":(mark>0?"+":"−")+Math.abs(mark);p.setColor(INK);p.setTextSize(dp(8));c.drawText(text,dp(26),y+dp(3),p);c.drawText(text,w-dp(26),y+dp(3),p);}
            for(int i=0;i<curve.length;i++){
                float x=left()+column*(i+.5f),y=place(curve[i]);
                p.setColor(modern?Color.rgb(200,200,200):MUTED);for(int mark=12;mark>=-12;mark-=3){float reach=dp(mark%6==0?15:11),at=place(mark);c.drawRect(x-reach,at-dp(.4f),x-dp(6),at+dp(.4f),p);c.drawRect(x+dp(6),at-dp(.4f),x+reach,at+dp(.4f),p);}
                drawSlot(c,x,y,zero);drawCap(c,x,y,i==active);
                p.setTypeface(engraved);p.setTextAlign(Paint.Align.CENTER);p.setColor(curve[i]!=0&&eqEnabled?LED:INK);p.setTextSize(dp(7.5f));c.drawText(curve[i]==0?"0":String.format(Locale.US,"%+.1f",curve[i]),x,dp(24),p);
                p.setColor(INK);p.setTextSize(dp(8));c.drawText(formatFrequency(MediaPlayer.Equalizer.getBandFrequency(i)),x,bottom()+dp(20),p);
            }
            p.setTextAlign(Paint.Align.RIGHT);p.setTextSize(dp(6));p.setColor(MUTED);c.drawText(String.format(Locale.US,"PREAMP %+.1f dB",equalizer.getPreAmp()-Tone.UNCHANGED),w-dp(modern?30:10),getHeight()-dp(modern?6:5),p);p.setTextAlign(Paint.Align.LEFT);
        }
        private void drawSlot(Canvas c,float x,float y,float zero){
            float half=dp(modern?2:2.5f),from=top()-dp(5),to=bottom()+dp(5);
            if(!modern){p.setColor(shine(170));c.drawRoundRect(new RectF(x-half,from,x+half+dp(1),to+dp(1)),half,half,p);}
            p.setColor(modern?Color.rgb(214,214,214):black?Color.rgb(10,10,11):Color.rgb(24,22,20));c.drawRoundRect(new RectF(x-half,from,x+half,to),half,half,p);
            if(!eqEnabled||y==zero)return;
            float lamp=dp(modern?2:1.3f);p.setColor(modern?LED:GLOW);if(black)p.setColor(LED);c.drawRect(x-lamp,Math.min(y,zero),x+lamp,Math.max(y,zero),p);
        }
        private void drawCap(Canvas c,float x,float y,boolean touched){
            if(modern){p.setColor(touched?LED:INK);c.drawCircle(x,y,dp(touched?10:9),p);p.setColor(CARD);c.drawCircle(x,y,dp(3),p);return;}
            float wide=dp(13),high=dp(7.5f);
            p.setColor(Color.argb(black?90:70,0,0,0));c.drawRoundRect(new RectF(x-wide-dp(.5f),y-high+dp(1.5f),x+wide+dp(.5f),y+high+dp(3)),dp(2.5f),dp(2.5f),p);      // its shadow on the plate
            p.setColor(Color.BLACK);p.setShader(new android.graphics.LinearGradient(0,y-high,0,y+high,black?new int[]{Color.rgb(86,86,89),Color.rgb(62,62,64),Color.rgb(44,44,46),Color.rgb(62,62,64),Color.rgb(50,50,52)}:new int[]{Color.rgb(248,244,236),Color.rgb(206,200,190),Color.rgb(142,136,127),Color.rgb(214,208,198),Color.rgb(150,144,135)},new float[]{0,.3f,.5f,.7f,1},android.graphics.Shader.TileMode.CLAMP));
            c.drawRoundRect(new RectF(x-wide,y-high,x+wide,y+high),dp(2),dp(2),p);p.setShader(null);
            p.setColor(black||touched?LED:Color.rgb(30,28,26));c.drawRect(x-wide+dp(2),y-dp(.8f),x+wide-dp(2),y+dp(.8f),p);      // the line that points at the scale
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(activeCustom<0)return false;
            int what=e.getActionMasked();
            if(what==MotionEvent.ACTION_DOWN){
                swipeBlocked=true;active=Math.max(0,Math.min(curve.length-1,(int)((e.getX()-left())/column())));
                boolean twice=active==tapped&&e.getEventTime()-tappedAt<350;tapped=twice?-1:active;tappedAt=e.getEventTime();
                if(twice){setGain(0);active=-1;}else{held=Math.abs(e.getY()-place(curve[active]))<dp(12)?e.getY()-place(curve[active]):0;setGain(gainAt(e.getY()-held));}invalidate();
            }else if(what==MotionEvent.ACTION_MOVE&&active>=0)setGain(gainAt(e.getY()-held));
            else if(what==MotionEvent.ACTION_UP||what==MotionEvent.ACTION_CANCEL){active=-1;invalidate();}
            return true;
        }
        private float gainAt(float touchY){float gain=12f-(touchY-top())/Math.max(1f,bottom()-top())*24f;return Math.round(Math.max(-12f,Math.min(12f,gain))*2f)/2f;}
        private void setGain(float gain){
            if(gain==curve[active])return;
            clicks.play(Clicks.TICK);curve[active]=gain;saveCurve();tune();
            setContentDescription(formatFrequency(MediaPlayer.Equalizer.getBandFrequency(active))+" at "+String.format(Locale.US,"%+.1f decibels",gain));invalidate();
        }
    }

}
