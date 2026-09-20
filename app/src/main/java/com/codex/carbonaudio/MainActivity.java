package com.codex.carbonaudio;

import android.Manifest;
import android.app.Activity;
import android.media.AudioManager;
import android.media.MediaCodec;
import android.media.MediaExtractor;
import android.media.MediaFormat;
import android.content.ContentUris;
import android.content.res.ColorStateList;
import android.content.Context;
import android.content.Intent;
import android.database.Cursor;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Rect;
import android.graphics.LinearGradient;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.os.Handler;
import android.content.pm.PackageManager;
import android.provider.MediaStore;
import android.provider.Settings;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.MotionEvent;
import android.view.Window;
import android.view.WindowManager;
import android.widget.AdapterView;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.SearchView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;

import org.videolan.libvlc.LibVLC;
import org.videolan.libvlc.Media;
import org.videolan.libvlc.MediaPlayer;

import java.io.InputStream;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.ShortBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Locale;
import java.util.Random;
import java.lang.reflect.Method;

public final class MainActivity extends Activity {
    private static final int MEDIA_PERMISSION_REQUEST = 41;
    private static final int BG = Color.rgb(255, 255, 255);      // Pure white across all screens
    private static final int SURFACE = Color.rgb(255, 255, 255); // Carbon White
    private static final int RAISED = Color.rgb(255, 255, 255);
    private static final int LINE = Color.rgb(141, 141, 141);    // Carbon Gray 50
    private static final int WHITE = Color.rgb(22, 22, 22);      // Carbon Gray 100 / ink
    private static final int MUTED = Color.rgb(82, 82, 82);      // Carbon Gray 70
    private static final int BLUE = Color.rgb(15, 98, 254); // Carbon Blue 60
    private static final int ORANGE = Color.rgb(242, 92, 0);
    private static final int CYAN = Color.rgb(120, 169, 255);
    private static final int PINK = Color.rgb(239, 83, 125);

    private final ArrayList<Track> library = new ArrayList<>();
    private final ArrayList<Track> visible = new ArrayList<>();
    private final Handler handler = new Handler();
    private final Random random = new Random();
    private LibVLC libVLC;
    private MediaPlayer player;
    private TrackAdapter adapter;
    private ListView list;
    private TextView status, count, nowTitle, nowArtist, time;
    private ImageView art;
    private CassetteView cassette;
    private ProgressBar progress;
    private ImageButton play;
    private LinearLayout host;
    private WaveformView waveform;
    private RetroVuMeterView vuMeter;
    private int currentIndex = -1;
    private int playlistSort = 0;
    private String playlistQuery = "";
    private Button songsTab, artistsTab, albumsTab;
    private boolean shuffle;
    private int playbackMode;
    private boolean htcBeatsActive;
    private MediaPlayer.Equalizer equalizer;
    private String eqProfile="BEATS";
    private int activeCustom=-1;
    private boolean eqEnabled=true;
    private int currentPage=0;
    private float swipeDownX,swipeDownY;
    private boolean swipeBlocked;
    private long pageChangedAt;
    private volatile float[] waveformPeaks = new float[120];
    private volatile String waveformPath = "";
    private final Runnable waveTick = new Runnable() {
        @Override public void run() {
            if (waveform != null) waveform.invalidate();
            if (cassette != null) cassette.invalidate();
            if (vuMeter != null) vuMeter.invalidate();
            if (currentPage==1 && adapter!=null) adapter.notifyDataSetChanged();
            handler.postDelayed(this,player!=null&&player.isPlaying()?60:500);
        }
    };

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN,
                WindowManager.LayoutParams.FLAG_FULLSCREEN);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        createPlayer();
        enableHtcBeats();
        buildInterface();
        ensureMediaPermission();
    }

    private void ensureMediaPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) { loadLibrary(); return; }
        String permission=Build.VERSION.SDK_INT>=33?Manifest.permission.READ_MEDIA_AUDIO:Manifest.permission.READ_EXTERNAL_STORAGE;
        if (checkSelfPermission(permission)==PackageManager.PERMISSION_GRANTED) loadLibrary();
        else requestPermissions(new String[]{permission},MEDIA_PERMISSION_REQUEST);
    }

    @Override public void onRequestPermissionsResult(int requestCode,String[] permissions,int[] results){
        super.onRequestPermissionsResult(requestCode,permissions,results);
        if(requestCode==MEDIA_PERMISSION_REQUEST&&results.length>0&&results[0]==PackageManager.PERMISSION_GRANTED)loadLibrary();
    }

    private void createPlayer() {
        ArrayList<String> options = new ArrayList<>();
        options.add("--audio-time-stretch");
        options.add("--no-video");
        options.add("--avcodec-skiploopfilter=4");
        libVLC = new LibVLC(this, options);
        player = new MediaPlayer(libVLC);
        player.setEventListener(event -> runOnUiThread(() -> onPlayerEvent(event)));
    }

    private void buildInterface() {
        host = column();
        host.setBackgroundColor(BG);
        setContentView(host);
        showPlayerScreen();
    }

    private void showPlayerScreen() {
        currentPage=0;
        host.removeAllViews();
        FrameLayout deck=new FrameLayout(this);deck.setBackgroundColor(BG);host.addView(deck,new LinearLayout.LayoutParams(-1,-1));
        cassette=new CassetteView(this);if(currentIndex>=0)cassette.setTrack(library.get(currentIndex).title,library.get(currentIndex).artist,library.get(currentIndex).album);deck.addView(cassette,new FrameLayout.LayoutParams(-1,-1));
        status=label("",10,Color.WHITE,true);status.setVisibility(View.INVISIBLE);deck.addView(status,frameAt(0,0,1,1));
        ImageButton bluetooth=iconButton(R.drawable.ic_material_bluetooth,v->startActivity(new Intent(Settings.ACTION_BLUETOOTH_SETTINGS)),false);bluetooth.setColorFilter(Color.BLACK);deck.addView(bluetooth,frameAt(588,8,44,44));
        count=label(library.size()+" TRACKS",9,Color.WHITE,true);count.setVisibility(View.INVISIBLE);deck.addView(count,frameAt(0,0,1,1));
        nowTitle=label(currentIndex>=0?library.get(currentIndex).title:"Select a track",10,Color.WHITE,true);nowTitle.setVisibility(View.INVISIBLE);deck.addView(nowTitle,frameAt(0,0,1,1));
        nowArtist=label(currentIndex>=0?library.get(currentIndex).artist:library.size()+" tracks ready",10,Color.WHITE,false);nowArtist.setVisibility(View.INVISIBLE);deck.addView(nowArtist,frameAt(0,0,1,1));
        waveform=null;time=label("",1,Color.TRANSPARENT,false);time.setVisibility(View.INVISIBLE);deck.addView(time,frameAt(0,0,1,1));progress=null;
        deck.addView(new VerticalVolumeView(this),frameAt(20,92,44,166));
        deck.addView(modeButton("ARTIST",1),frameAt(558,92,72,42));deck.addView(modeButton("ALBUM",2),frameAt(558,146,72,42));deck.addView(modeButton("SHUFFLE",3),frameAt(558,200,72,42));
        LinearLayout controls=row();controls.setGravity(Gravity.CENTER);controls.setBackgroundColor(Color.TRANSPARENT);controls.setPadding(dp(6),0,dp(6),0);
        ImageButton previous=iconButton(R.drawable.ic_material_skip_previous,v->previous(),false);previous.setColorFilter(Color.BLACK);controls.addView(previous,circleLp(48,4));
        play=iconButton(player!=null&&player.isPlaying()?R.drawable.ic_material_pause:R.drawable.ic_material_play,v->togglePlay(),true);play.setColorFilter(ORANGE);controls.addView(play,circleLp(60,6));
        ImageButton next=iconButton(R.drawable.ic_material_skip_next,v->next(),false);next.setColorFilter(Color.BLACK);controls.addView(next,circleLp(48,4));
        deck.addView(controls,frameAt(240,246,200,54));
        if(currentIndex>=0)extractWaveform(library.get(currentIndex));
        startWaveRefresh();
    }

    private void showLibraryScreen() {
        currentPage=1;
        handler.removeCallbacks(waveTick);
        host.removeAllViews();
        FrameLayout screen=new FrameLayout(this);screen.setBackgroundColor(BG);host.addView(screen,new LinearLayout.LayoutParams(-1,-1));
        FrameLayout inlay=new FrameLayout(this);inlay.setBackgroundColor(BG);screen.addView(inlay,frameAt(10,8,620,344));
        TextView archive=label("MIXTape Launcher  •  AUDIO ARCHIVE",10,WHITE,false);inlay.addView(archive,frameAt(10,5,300,24));
        TextView year=label("2026 ©    ◉",10,MUTED,false);year.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);inlay.addView(year,frameAt(450,5,112,24));
        LinearLayout top=row();
        songsTab=playlistTab("SONGS",0); artistsTab=playlistTab("ARTISTS",1); albumsTab=playlistTab("ALBUMS",2);
        top.addView(songsTab,new LinearLayout.LayoutParams(0,dp(30),1f));top.addView(artistsTab,new LinearLayout.LayoutParams(0,dp(30),1f));top.addView(albumsTab,new LinearLayout.LayoutParams(0,dp(30),1f));inlay.addView(top,frameAt(10,29,500,30));
        count=label("",1,Color.TRANSPARENT,false);count.setVisibility(View.INVISIBLE);inlay.addView(count,frameAt(0,0,1,1));
        updatePlaylistTabs();
        SearchView search=new SearchView(this);search.setQueryHint("Find a song, artist or album");search.setIconifiedByDefault(false);search.setBackgroundColor(Color.TRANSPARENT);search.setVisibility(View.GONE);
        int searchId=getResources().getIdentifier("search_src_text","id","android");TextView searchText=(TextView)search.findViewById(searchId);if(searchText!=null){searchText.setTextColor(WHITE);searchText.setHintTextColor(MUTED);searchText.setTextSize(11);}
        int magId=getResources().getIdentifier("search_mag_icon","id","android");ImageView mag=(ImageView)search.findViewById(magId);if(mag!=null)mag.setColorFilter(WHITE);int closeId=getResources().getIdentifier("search_close_btn","id","android");ImageView close=(ImageView)search.findViewById(closeId);if(close!=null)close.setColorFilter(WHITE);
        search.setOnQueryTextListener(new SearchView.OnQueryTextListener(){ public boolean onQueryTextSubmit(String q){filter(q);return true;} public boolean onQueryTextChange(String q){filter(q);return true;} });
        inlay.addView(search,frameAt(6,29,500,34));
        FrameLayout searchCircle=new FrameLayout(this);searchCircle.setBackground(oval(Color.TRANSPARENT,LINE));ImageButton searchButton=iconButton(R.drawable.ic_material_search,v->{boolean opening=search.getVisibility()!=View.VISIBLE;search.setVisibility(opening?View.VISIBLE:View.GONE);if(opening){search.setIconified(false);search.requestFocus();}else{search.setQuery("",false);filter("");}} ,false);searchButton.setColorFilter(WHITE);searchButton.setContentDescription("Open playlist search");searchCircle.addView(searchButton,new FrameLayout.LayoutParams(-1,-1));inlay.addView(searchCircle,frameAt(518,24,38,38));
        View rule=new View(this);rule.setBackgroundColor(LINE);inlay.addView(rule,frameAt(12,63,544,1));
        list=new ListView(this);list.setBackgroundColor(Color.TRANSPARENT);list.setDivider(null);list.setDividerHeight(0);list.setSelector(android.R.color.transparent);list.setVerticalScrollBarEnabled(false);
        adapter=new TrackAdapter(); list.setAdapter(adapter); list.setOnItemClickListener((p,v,pos,id)->{playTrack(visible.get(pos));showPlayerScreen();});
        inlay.addView(list,frameAt(10,66,552,268));inlay.addView(new InlaySpineView(this),frameAt(568,28,44,304));
        showAll();
        startWaveRefresh();
    }

    private void showEqualizerScreen() {
        currentPage=-1;
        handler.removeCallbacks(waveTick);host.removeAllViews();
        int ivory=BG,ink=WHITE;FrameLayout console=new FrameLayout(this);console.setBackgroundColor(BG);host.addView(console,new LinearLayout.LayoutParams(-1,-1));
        ImageView eqMark=new ImageView(this);eqMark.setImageResource(R.drawable.ic_material_equalizer);eqMark.setColorFilter(ink);eqMark.setPadding(dp(8),dp(8),dp(8),dp(8));console.addView(eqMark,frameAt(12,6,42,42));
        Switch power=new Switch(this);power.setText(eqEnabled?" EQ ON":" EQ OFF");power.setTextColor(ink);power.setTextSize(9);if(Build.VERSION.SDK_INT>=Build.VERSION_CODES.M){power.setThumbTintList(ColorStateList.valueOf(ORANGE));power.setTrackTintList(ColorStateList.valueOf(RAISED));}power.setChecked(eqEnabled);power.setContentDescription("Equalizer power");power.setOnCheckedChangeListener((button,checked)->{eqEnabled=checked;player.setEqualizer(checked?equalizer:null);button.setText(checked?" EQ ON":" EQ OFF");});console.addView(power,frameAt(52,8,100,38));
        TextView title=label("MIXTAPE SOUND CHARACTER",15,ink,true);title.setGravity(Gravity.CENTER);console.addView(title,frameAt(170,7,292,40));
        TextView dsp=label(htcBeatsActive?"HTC BEATS  •  ACTIVE":"SOFTWARE EQ",9,htcBeatsActive?ORANGE:MUTED,true);dsp.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);console.addView(dsp,frameAt(466,8,158,38));
        LinearLayout presets=row();for(String name:new String[]{"FLAT","BEATS","ROCK","VOCAL","JAZZ","CLASSIC","ELECTRO"}){Button b=button(name,8,ink,v->{activeCustom=-1;applyEqProfile(((Button)v).getText().toString());showEqualizerScreen();});boolean active=activeCustom<0&&name.equals(eqProfile);b.setTextColor(active?ORANGE:ink);b.setBackgroundColor(Color.TRANSPARENT);b.setElevation(0);b.setPadding(0,0,0,0);b.setMinHeight(0);b.setGravity(Gravity.CENTER);presets.addView(b,new LinearLayout.LayoutParams(0,dp(34),1f));}console.addView(presets,frameAt(16,46,608,34));
        LinearLayout customs=row();for(int i=0;i<3;i++){final int slot=i;String name="CUSTOM "+(i+1);Button b=button(name,9,ink,v->{loadCustomEq(slot);showEqualizerScreen();});boolean active=activeCustom==i;b.setTextColor(active?ORANGE:ink);b.setBackgroundColor(Color.TRANSPARENT);b.setElevation(0);b.setPadding(0,0,0,0);b.setMinHeight(0);b.setGravity(Gravity.CENTER);customs.addView(b,new LinearLayout.LayoutParams(0,dp(34),1f));}console.addView(customs,frameAt(16,82,608,34));
        console.addView(new ProEqBankView(this),frameAt(16,120,608,206));
        TextView note=label(activeCustom>=0?"CUSTOM SLOT — EDITABLE  •  AUTO-SAVED":"FACTORY PRESET — LOCKED  •  SELECT A CUSTOM SLOT TO EDIT",8,activeCustom>=0?ORANGE:MUTED,true);note.setGravity(Gravity.CENTER);console.addView(note,frameAt(70,332,500,18));
        startWaveRefresh();
    }

    private void applyEqProfile(String profile){
        eqProfile=profile;equalizer=MediaPlayer.Equalizer.create();int bands=MediaPlayer.Equalizer.getBandCount();float pre="BEATS".equals(profile)?-4f:"ROCK".equals(profile)?-3f:-2f;equalizer.setPreAmp("FLAT".equals(profile)?0:pre);
        for(int i=0;i<bands;i++){float hz=MediaPlayer.Equalizer.getBandFrequency(i),gain=0;if("BEATS".equals(profile))gain=hz<100?6:hz<300?4:hz<1500?-1:hz<6000?2:3;else if("ROCK".equals(profile))gain=hz<200?4:hz<1000?1:hz<4000?3:2;else if("VOCAL".equals(profile))gain=hz<250?-2:hz<5000?4:1;else if("JAZZ".equals(profile))gain=hz<160?2:hz<1200?1:hz<6000?2:3;else if("CLASSIC".equals(profile))gain=hz<160?2:hz<1000?0:hz<6000?1:2;else if("ELECTRO".equals(profile))gain=hz<160?6:hz<600?2:hz<2500?-2:4;equalizer.setAmp(i,gain);}player.setEqualizer(equalizer);
    }
    private void loadCustomEq(int slot){activeCustom=slot;eqProfile="CUSTOM "+(slot+1);equalizer=MediaPlayer.Equalizer.create();int bands=MediaPlayer.Equalizer.getBandCount();android.content.SharedPreferences prefs=getSharedPreferences("mixtape_eq",MODE_PRIVATE);for(int i=0;i<bands;i++)equalizer.setAmp(i,prefs.getFloat("custom_"+slot+"_band_"+i,0f));equalizer.setPreAmp(prefs.getFloat("custom_"+slot+"_preamp",0f));if(eqEnabled)player.setEqualizer(equalizer);}
    private void enableHtcBeats(){
        try{AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);Method m=AudioManager.class.getMethod("setParameters",String.class);m.invoke(audio,"global_effect=Beats");htcBeatsActive=true;}catch(Exception ignored){htcBeatsActive=false;}
    }
    private String formatFrequency(float hz){return hz>=1000?String.format(Locale.US,"%.1fk",hz/1000f):String.format(Locale.US,"%.0fHz",hz);}

    private void loadLibrary() {
        library.clear();
        Uri uri = MediaStore.Audio.Media.EXTERNAL_CONTENT_URI;
        String[] cols = { MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE,
                MediaStore.Audio.Media.ARTIST, MediaStore.Audio.Media.ALBUM,
                MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.DATA,
                MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.TRACK };
        Cursor c = getContentResolver().query(uri, cols,
                MediaStore.Audio.Media.IS_MUSIC + "!=0", null,
                MediaStore.Audio.Media.ARTIST + " COLLATE NOCASE, " +
                        MediaStore.Audio.Media.ALBUM + " COLLATE NOCASE, " +
                        MediaStore.Audio.Media.TRACK);
        if (c != null) {
            while (c.moveToNext()) {
                String path = c.getString(5);
                String lowerPath = path == null ? "" : path.toLowerCase(Locale.US);
                if (new File(path == null ? "" : path).isFile() && c.getLong(6) > 0 &&
                        lowerPath.contains("/music/") &&
                        (lowerPath.endsWith(".mp3") || lowerPath.endsWith(".flac"))) {
                    library.add(new Track(c.getLong(0), safe(c.getString(1), "Unknown title"),
                            safe(c.getString(2), "Unknown artist"), safe(c.getString(3), "Unknown album"),
                            c.getLong(4), path, c.getLong(6)));
                }
            }
            c.close();
        }
        showAll();
        status.setText("MIXTAPE | " + library.size() + " FILES");
        nowArtist.setText(library.size() + " tracks ready");
    }

    private void playTrack(Track track) {
        currentIndex = library.indexOf(track);
        Media media = new Media(libVLC, Uri.parse("file://" + track.path));
        media.addOption(":no-video");
        player.setMedia(media);
        media.release();
        player.play();
        extractWaveform(track);
        nowTitle.setText(track.title);
        nowArtist.setText(track.artist + "\n" + track.album);
        if(cassette!=null)cassette.setTrack(track.title,track.artist,track.album);
        play.setImageResource(R.drawable.ic_material_pause);
    }

    private void onPlayerEvent(MediaPlayer.Event event) {
        if (event.type == MediaPlayer.Event.Playing) play.setImageResource(R.drawable.ic_material_pause);
        else if (event.type == MediaPlayer.Event.Paused || event.type == MediaPlayer.Event.Stopped)
            play.setImageResource(R.drawable.ic_material_play);
        else if (event.type == MediaPlayer.Event.EndReached) next();
        if (event.type == MediaPlayer.Event.TimeChanged || event.type == MediaPlayer.Event.LengthChanged) {
            long length = Math.max(0, player.getLength()), pos = Math.max(0, player.getTime());
            if (progress != null) progress.setProgress(length > 0 ? (int)(pos * 1000 / length) : 0);
            if (time != null) time.setText(formatTime(pos) + "  /  " + formatTime(length));
            if (waveform != null) waveform.invalidate();
        }
    }

    private void togglePlay() {
        if (currentIndex < 0 && !library.isEmpty()) playTrack(library.get(0));
        else if (player.isPlaying()) player.pause(); else player.play();
    }
    private void next() {
        advanceTrack(1);
    }
    private void previous() {
        advanceTrack(-1);
    }
    private void advanceTrack(int direction){if(library.isEmpty())return;if(playbackMode==3){playTrack(library.get(random.nextInt(library.size())));return;}ArrayList<Track> pool=new ArrayList<>();Track current=currentIndex>=0&&currentIndex<library.size()?library.get(currentIndex):null;for(Track t:library){if(playbackMode==1&&current!=null&&!t.artist.equalsIgnoreCase(current.artist))continue;if(playbackMode==2&&current!=null&&!t.album.equalsIgnoreCase(current.album))continue;pool.add(t);}if(pool.isEmpty())pool.addAll(library);int at=current==null?-1:pool.indexOf(current);int next=(at+direction+pool.size())%pool.size();playTrack(pool.get(next));}
    private void selectPlaybackMode(int mode){playbackMode=playbackMode==mode?0:mode;shuffle=playbackMode==3;showPlayerScreen();}
    private void toggleShuffle() {
        shuffle = !shuffle;
        status.setText(shuffle ? "SHUFFLE | ON" : "SHUFFLE | OFF");
    }
    private void showAll() {
        visible.clear(); visible.addAll(library);
        sortVisible();
        if (adapter != null) adapter.notifyDataSetChanged();
        if (count != null) count.setText(visible.size() + " TRACKS");
    }
    private void filter(String q) {
        playlistQuery=q==null?"":q; String needle = playlistQuery.trim().toLowerCase(Locale.US);
        visible.clear();
        for (Track t : library) if (needle.length() == 0 ||
                (t.title + " " + t.artist + " " + t.album).toLowerCase(Locale.US).contains(needle)) visible.add(t);
        sortVisible();
        adapter.notifyDataSetChanged(); count.setText(visible.size() + " TRACKS");
    }
    private Button playlistTab(String text,final int mode) {
        Button b=button(text,9,WHITE,v->{playlistSort=mode;updatePlaylistTabs();filter(playlistQuery);});
        b.setAllCaps(false);b.setPadding(dp(4),0,dp(4),0);return b;
    }
    private void updatePlaylistTabs() {
        Button[] tabs={songsTab,artistsTab,albumsTab};
        for(int i=0;i<tabs.length;i++)if(tabs[i]!=null){boolean active=i==playlistSort;tabs[i].setTextColor(active?ORANGE:WHITE);tabs[i].setBackgroundColor(Color.TRANSPARENT);tabs[i].setElevation(0);}
    }
    private void sortVisible() {
        Collections.sort(visible,(a,b)->{
            int c;
            if(playlistSort==1){c=a.artist.compareToIgnoreCase(b.artist);if(c!=0)return c;c=a.album.compareToIgnoreCase(b.album);if(c!=0)return c;}
            else if(playlistSort==2){c=a.album.compareToIgnoreCase(b.album);if(c!=0)return c;c=a.artist.compareToIgnoreCase(b.artist);if(c!=0)return c;}
            c=a.title.compareToIgnoreCase(b.title);return c!=0?c:Long.compare(a.id,b.id);
        });
    }

    private Bitmap albumArt(long albumId) {
        try {
            Uri u = ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId);
            InputStream in = getContentResolver().openInputStream(u);
            Bitmap b = BitmapFactory.decodeStream(in); if (in != null) in.close(); return b;
        } catch (Exception ignored) { return null; }
    }

    @Override protected void onResume() {
        super.onResume();
        getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_FULLSCREEN |
                View.SYSTEM_UI_FLAG_HIDE_NAVIGATION | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    }
    @Override protected void onNewIntent(Intent intent){super.onNewIntent(intent);setIntent(intent);if(host!=null)showPlayerScreen();}
    @Override protected void onUserLeaveHint(){if(host!=null&&currentPage!=0)showPlayerScreen();super.onUserLeaveHint();}
    @Override public boolean dispatchTouchEvent(MotionEvent event){
        if(event.getAction()==MotionEvent.ACTION_DOWN){swipeDownX=event.getX();swipeDownY=event.getY();swipeBlocked=false;if(currentPage==0&&waveform!=null){Rect r=new Rect();waveform.getGlobalVisibleRect(r);swipeBlocked=r.contains((int)swipeDownX,(int)swipeDownY);}}
        boolean handled=super.dispatchTouchEvent(event);
        if(event.getAction()==MotionEvent.ACTION_UP&&!swipeBlocked&&System.currentTimeMillis()-pageChangedAt>700){float dx=event.getX()-swipeDownX,dy=Math.abs(event.getY()-swipeDownY);if(Math.abs(dx)>dp(70)&&dy<dp(55)){pageChangedAt=System.currentTimeMillis();if(dx>0){if(currentPage==1)showPlayerScreen();else if(currentPage==0)showEqualizerScreen();}else{if(currentPage==-1)showPlayerScreen();else if(currentPage==0)showLibraryScreen();}return true;}}
        return handled;
    }
    @Override protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        if (player != null) player.release();
        if (libVLC != null) libVLC.release();
        super.onDestroy();
    }

    private final class TrackAdapter extends BaseAdapter {
        public int getCount() { return visible.size(); }
        public Track getItem(int p) { return visible.get(p); }
        public long getItemId(int p) { return visible.get(p).id; }
        public View getView(int p, View reuse, ViewGroup parent) {
            LinearLayout row = reuse instanceof LinearLayout ? (LinearLayout) reuse : trackRow();
            Track t = getItem(p);
            boolean playing=library.indexOf(t)==currentIndex&&player!=null&&player.isPlaying();String pulse=(System.currentTimeMillis()/450)%2==0?"▶":"▸";TextView title=(TextView)row.getChildAt(0);title.setText(String.format(Locale.US,"%s%02d  %s",playing?pulse+" ":"",p+1,t.title));title.setTextColor(playing?ORANGE:WHITE);
            ((TextView)row.getChildAt(1)).setText(formatTime(t.duration));
            return row;
        }
        private LinearLayout trackRow() {
            LinearLayout r=row();r.setGravity(Gravity.CENTER_VERTICAL);r.setPadding(dp(2),0,dp(5),0);r.setBackgroundColor(Color.TRANSPARENT);
            TextView title=label("",11,WHITE,false);title.setSingleLine(true);r.addView(title,new LinearLayout.LayoutParams(0,dp(27),1f));
            TextView duration=label("",9,MUTED,false);duration.setGravity(Gravity.RIGHT|Gravity.CENTER_VERTICAL);r.addView(duration,new LinearLayout.LayoutParams(dp(48),dp(27)));
            r.setLayoutParams(new ListView.LayoutParams(-1,dp(27)));
            return r;
        }
    }

    private static final class Track {
        final long id, albumId, duration; final String title, artist, album, path;
        Track(long id, String title, String artist, String album, long albumId, String path, long duration) {
            this.id=id; this.title=title; this.artist=artist; this.album=album;
            this.albumId=albumId; this.path=path; this.duration=duration;
        }
    }

    private LinearLayout row() { LinearLayout v=new LinearLayout(this); v.setOrientation(LinearLayout.HORIZONTAL); return v; }
    private LinearLayout column() { LinearLayout v=new LinearLayout(this); v.setOrientation(LinearLayout.VERTICAL); return v; }
    private TextView label(String s, int sp, int color, boolean bold) {
        TextView v=new TextView(this); v.setText(s); v.setTextSize(sp); v.setTextColor(color);
        v.setGravity(Gravity.CENTER_VERTICAL); if (bold) v.setTypeface(Typeface.DEFAULT, Typeface.BOLD); return v;
    }
    private Button navButton(String s, View.OnClickListener click) {
        Button b=button(s, 10, WHITE, click); LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(-1,dp(42));
        lp.topMargin=dp(6); b.setLayoutParams(lp); return b;
    }
    private Button compactButton(String s, View.OnClickListener click) {
        Button b=button(s,11,WHITE,click); b.setPadding(dp(4),0,dp(4),0); b.setBackground(panel(RAISED,LINE,0)); return b;
    }
    private Button roundControl(String s, View.OnClickListener click) {
        Button b=button(s,18,WHITE,click); b.setPadding(0,0,0,0); b.setBackground(oval(RAISED,LINE)); return b;
    }
    private View modeButton(String text,int mode){return new ModeButtonView(this,text,mode);}
    private ImageButton iconButton(int drawable, View.OnClickListener click, boolean blue) {
        ImageButton b=new ImageButton(this); b.setImageResource(drawable); b.setColorFilter(blue?BLUE:Color.BLACK);
        String description="Control";
        if(drawable==R.drawable.ic_carbon_play||drawable==R.drawable.ic_material_play)description="Play";else if(drawable==R.drawable.ic_carbon_pause||drawable==R.drawable.ic_material_pause)description="Pause";
        else if(drawable==R.drawable.ic_carbon_previous||drawable==R.drawable.ic_material_skip_previous)description="Previous track";else if(drawable==R.drawable.ic_carbon_next||drawable==R.drawable.ic_material_skip_next)description="Next track";
        else if(drawable==R.drawable.ic_carbon_stop)description="Stop";else if(drawable==R.drawable.ic_carbon_playlist)description="Open playlist";
        else if(drawable==R.drawable.ic_carbon_shuffle||drawable==R.drawable.ic_material_shuffle)description="Toggle shuffle";else if(drawable==R.drawable.ic_carbon_bluetooth||drawable==R.drawable.ic_material_bluetooth)description="Bluetooth settings";
        else if(drawable==R.drawable.ic_carbon_add)description="Volume up";else if(drawable==R.drawable.ic_carbon_subtract)description="Volume down";
        b.setContentDescription(description);
        b.setScaleType(ImageView.ScaleType.CENTER_INSIDE); b.setPadding(dp(13),dp(13),dp(13),dp(13));
        b.setBackgroundColor(Color.TRANSPARENT); b.setElevation(0); b.setOnClickListener(click); return b;
    }
    private GradientDrawable oval(int fill,int stroke) {
        GradientDrawable g=new GradientDrawable(); g.setShape(GradientDrawable.OVAL); g.setColor(fill); g.setStroke(dp(1),stroke); return g;
    }
    private FrameLayout.LayoutParams frameAt(int left,int top,int width,int height) {
        FrameLayout.LayoutParams lp=new FrameLayout.LayoutParams(dp(width),dp(height)); lp.leftMargin=dp(left); lp.topMargin=dp(top); return lp;
    }
    private LinearLayout.LayoutParams circleLp(int size,int margin) {
        LinearLayout.LayoutParams lp=new LinearLayout.LayoutParams(dp(size),dp(size));lp.leftMargin=dp(margin);lp.rightMargin=dp(margin);return lp;
    }
    private void volumeBy(int delta) {
        AudioManager a=(AudioManager)getSystemService(AUDIO_SERVICE);
        int max=a.getStreamMaxVolume(AudioManager.STREAM_MUSIC);
        int next=Math.max(0,Math.min(max,a.getStreamVolume(AudioManager.STREAM_MUSIC)+(delta>0?1:-1)));
        a.setStreamVolume(AudioManager.STREAM_MUSIC,next,AudioManager.FLAG_SHOW_UI);
    }
    private void startWaveRefresh() { handler.removeCallbacks(waveTick); handler.post(waveTick); }

    private void extractWaveform(final Track track) {
        if(track.path.equals(waveformPath)&&waveformPeaks.length==120){if(waveform!=null)waveform.invalidate();return;}
        waveformPath=track.path; waveformPeaks=new float[120]; if(waveform!=null)waveform.invalidate();
        new Thread(() -> {
            MediaExtractor ex=new MediaExtractor(); MediaCodec codec=null; ArrayList<Float> samples=new ArrayList<>();
            try {
                ex.setDataSource(track.path); int audio=-1; MediaFormat format=null;
                for(int i=0;i<ex.getTrackCount();i++){MediaFormat f=ex.getTrackFormat(i);String mime=f.getString(MediaFormat.KEY_MIME);if(mime!=null&&mime.startsWith("audio/")){audio=i;format=f;break;}}
                if(audio<0||format==null)return; ex.selectTrack(audio); String mime=format.getString(MediaFormat.KEY_MIME);
                codec=MediaCodec.createDecoderByType(mime); codec.configure(format,null,null,0); codec.start();
                MediaCodec.BufferInfo info=new MediaCodec.BufferInfo(); boolean inputDone=false,outputDone=false;
                while(!outputDone){
                    if(!inputDone){int in=codec.dequeueInputBuffer(10000);if(in>=0){ByteBuffer b=codec.getInputBuffers()[in];b.clear();int n=ex.readSampleData(b,0);if(n<0){codec.queueInputBuffer(in,0,0,0,MediaCodec.BUFFER_FLAG_END_OF_STREAM);inputDone=true;}else{codec.queueInputBuffer(in,0,n,ex.getSampleTime(),0);ex.advance();}}}
                    int out=codec.dequeueOutputBuffer(info,10000);if(out>=0){ByteBuffer b=codec.getOutputBuffers()[out];b.position(info.offset);b.limit(info.offset+info.size);b.order(ByteOrder.LITTLE_ENDIAN);ShortBuffer shorts=b.asShortBuffer();long sum=0;int n=0;while(shorts.hasRemaining()){sum+=Math.abs((int)shorts.get());n++;}if(n>0)samples.add(Math.min(1f,(sum/(float)n)/12000f));codec.releaseOutputBuffer(out,false);if((info.flags&MediaCodec.BUFFER_FLAG_END_OF_STREAM)!=0)outputDone=true;}
                }
                float[] peaks=new float[120]; if(!samples.isEmpty()){for(int i=0;i<120;i++){int a=i*samples.size()/120,b=Math.max(a+1,(i+1)*samples.size()/120);float max=.06f;for(int j=a;j<b&&j<samples.size();j++)max=Math.max(max,samples.get(j));peaks[i]=max;}}
                if(track.path.equals(waveformPath)){waveformPeaks=peaks;runOnUiThread(()->{if(waveform!=null)waveform.invalidate();});}
            } catch(Exception ignored) {} finally {try{if(codec!=null){codec.stop();codec.release();}}catch(Exception ignored){}try{ex.release();}catch(Exception ignored){}}
        },"CarbonWaveform").start();
    }
    private Button control(String s, View.OnClickListener click) { return button(s, 17, WHITE, click); }
    private Button button(String s, int sp, int color, View.OnClickListener click) {
        Button b=new Button(this); b.setText(s); b.setTextSize(sp); b.setTextColor(color); b.setAllCaps(false);
        b.setTypeface(Typeface.DEFAULT,Typeface.BOLD); b.setBackground(panel(RAISED,LINE,18)); b.setElevation(dp(8)); b.setOnClickListener(click); return b;
    }
    private GradientDrawable panel(int fill, int stroke, int radius) {
        GradientDrawable g=new GradientDrawable(); g.setColor(fill); g.setCornerRadius(dp(radius)); g.setStroke(dp(1),stroke); return g;
    }
    private int dp(int n) { return Math.round(n*getResources().getDisplayMetrics().density); }
    private static String safe(String s,String fallback) { return s==null || s.trim().length()==0 || "<unknown>".equalsIgnoreCase(s)?fallback:s; }
    private static String formatTime(long ms) { long sec=Math.max(0,ms/1000); return (sec/60)+":"+String.format(Locale.US,"%02d",sec%60); }

    private final class VerticalVolumeView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final AudioManager audio=(AudioManager)getSystemService(AUDIO_SERVICE);
        VerticalVolumeView(Context c){super(c);setContentDescription("Vertical music volume control");}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f,top=dp(8),bottom=getHeight()-dp(23);int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC),value=audio.getStreamVolume(AudioManager.STREAM_MUSIC);float ratio=max==0?0:value/(float)max,y=bottom-(bottom-top)*ratio;p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(2));p.setColor(LINE);c.drawLine(x,top,x,bottom,p);p.setStrokeWidth(dp(3));p.setColor(ORANGE);c.drawLine(x,y,x,bottom,p);p.setStyle(Paint.Style.FILL);p.setColor(ORANGE);c.drawCircle(x,y,dp(6),p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.WHITE);c.drawCircle(x,y,dp(8),p);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(7));p.setTypeface(Typeface.DEFAULT_BOLD);p.setColor(WHITE);c.drawText("VOL",x,getHeight()-dp(4),p);p.setTextAlign(Paint.Align.LEFT);}
        @Override public boolean onTouchEvent(MotionEvent e){if(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE){swipeBlocked=true;float ratio=1f-Math.max(0f,Math.min(1f,(e.getY()-dp(8))/Math.max(1f,getHeight()-dp(31))));int max=audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC);audio.setStreamVolume(AudioManager.STREAM_MUSIC,Math.round(ratio*max),0);invalidate();return true;}return e.getAction()==MotionEvent.ACTION_UP;}
    }

    private final class ModeButtonView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final String label;private final int mode;
        ModeButtonView(Context c,String text,int value){super(c);label=text;mode=value;setContentDescription(text+" playback mode"+(playbackMode==mode?" active":""));setOnClickListener(v->selectPlaybackMode(mode));}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float x=getWidth()/2f;int color=playbackMode==mode?ORANGE:Color.rgb(35,35,35);p.setColor(color);p.setStrokeWidth(dp(2));p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
            if(mode==1){c.drawCircle(x,dp(10),dp(5),p);p.setStyle(Paint.Style.FILL);c.drawRoundRect(new RectF(x-dp(9),dp(17),x+dp(9),dp(26)),dp(4),dp(4),p);}
            else if(mode==2){p.setStyle(Paint.Style.FILL);c.drawCircle(x,dp(13),dp(10),p);p.setColor(Color.rgb(235,232,221));c.drawCircle(x,dp(13),dp(3),p);p.setColor(color);c.drawCircle(x+dp(5),dp(9),dp(2),p);}
            else{p.setStyle(Paint.Style.STROKE);c.drawLine(x-dp(11),dp(8),x-dp(5),dp(8),p);c.drawLine(x-dp(5),dp(8),x+dp(7),dp(20),p);c.drawLine(x+dp(7),dp(20),x+dp(11),dp(20),p);c.drawLine(x-dp(11),dp(20),x-dp(5),dp(20),p);c.drawLine(x-dp(5),dp(20),x+dp(7),dp(8),p);c.drawLine(x+dp(7),dp(8),x+dp(11),dp(8),p);p.setStyle(Paint.Style.FILL);android.graphics.Path a=new android.graphics.Path();a.moveTo(x+dp(11),dp(8));a.lineTo(x+dp(7),dp(5));a.lineTo(x+dp(7),dp(11));a.close();c.drawPath(a,p);a.reset();a.moveTo(x+dp(11),dp(20));a.lineTo(x+dp(7),dp(17));a.lineTo(x+dp(7),dp(23));a.close();c.drawPath(a,p);}
            p.setStyle(Paint.Style.FILL);p.setTypeface(Typeface.DEFAULT);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(7));p.setColor(color);c.drawText(label,x,getHeight()-dp(3),p);p.setTextAlign(Paint.Align.LEFT);}
    }

    private final class CassetteView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final Typeface titleTypeface;private final Bitmap mechanismImage;private String track="Select a track",artist="",album="";private boolean seeking;
        CassetteView(Context c){super(c);Typeface loaded;Bitmap image=null;try{loaded=Typeface.createFromAsset(getAssets(),"fonts/allura.ttf");}catch(RuntimeException ignored){loaded=Typeface.create("cursive",Typeface.ITALIC);}try(InputStream in=getAssets().open("images/cassette_mechanism.png")){image=BitmapFactory.decodeStream(in);}catch(Exception ignored){}titleTypeface=loaded;mechanismImage=image;setLayerType(View.LAYER_TYPE_SOFTWARE,null);setContentDescription("Realistic audio cassette player");}
        void setTrack(String title,String artistName,String albumName){track=title==null?"Untitled":title;artist=artistName==null?"":artistName;album=albumName==null?"":albumName;setContentDescription("Cassette playing "+track+" by "+artist+" from "+album);invalidate();}
        @Override protected void onDraw(Canvas c){drawWhiteScratchCassette(c);}
        private void drawWhiteScratchCassette(Canvas c){c.drawColor(BG);float w=getWidth(),h=getHeight(),leftX=dp(174),rightX=dp(346),cy=dp(166),reelR=dp(30);RectF body=new RectF(dp(7),dp(5),w-dp(7),h-dp(5));p.setStyle(Paint.Style.FILL);p.setColor(Color.WHITE);p.setShadowLayer(dp(5),0,dp(2),0x33000000);c.drawRoundRect(body,dp(12),dp(12),p);p.clearShadowLayer();p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(LINE);c.drawRoundRect(new RectF(dp(22),dp(19),w-dp(22),h-dp(39)),dp(10),dp(10),p);
            p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(titleTypeface);p.setTextSize(dp(30));p.setColor(BLUE);c.drawText(fitText(track,p,dp(230)),w/2f,dp(54),p);p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(9));p.setColor(WHITE);c.drawText(fitText(artist,p,dp(200)),w/2f,dp(74),p);
            RectF mechanism=new RectF(w/2f-dp(185),cy-dp(60),w/2f+dp(185),cy+dp(60));float cassetteRadius=dp(8);c.save();android.graphics.Path cassetteClip=new android.graphics.Path();cassetteClip.addRoundRect(mechanism,cassetteRadius,cassetteRadius,android.graphics.Path.Direction.CW);c.clipPath(cassetteClip);p.setStyle(Paint.Style.FILL);if(mechanismImage!=null)c.drawBitmap(mechanismImage,null,mechanism,p);else{p.setColor(Color.rgb(20,20,20));c.drawRoundRect(mechanism,cassetteRadius,cassetteRadius,p);}c.restore();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(LINE);c.drawRoundRect(mechanism,cassetteRadius,cassetteRadius,p);
            float seekLeft=w/2f-dp(150),seekRight=w/2f+dp(150),seekY=dp(239),ratio=player!=null&&player.getLength()>0?Math.max(0f,Math.min(1f,player.getTime()/(float)player.getLength())):0f;p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(2));p.setColor(LINE);c.drawLine(seekLeft,seekY,seekRight,seekY,p);float seekX=seekLeft+(seekRight-seekLeft)*ratio;p.setStrokeWidth(dp(3));p.setColor(ORANGE);c.drawLine(seekLeft,seekY,seekX,seekY,p);p.setStyle(Paint.Style.FILL);c.drawCircle(seekX,seekY,dp(6),p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.WHITE);c.drawCircle(seekX,seekY,dp(8),p);p.setStrokeCap(Paint.Cap.BUTT);
            p.setTextAlign(Paint.Align.CENTER);
            android.graphics.Path base=new android.graphics.Path();base.moveTo(dp(98),h-dp(66));base.lineTo(w-dp(98),h-dp(66));base.lineTo(w-dp(72),h);base.lineTo(dp(72),h);base.close();p.setColor(Color.WHITE);p.setShadowLayer(dp(4),0,-dp(2),0x33000000);c.drawPath(base,p);p.clearShadowLayer();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(LINE);c.drawPath(base,p);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.LEFT);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(14));float brandX=w/2f-dp(34);p.setColor(ORANGE);c.drawText("MIX",brandX,h-dp(34),p);p.setTypeface(Typeface.DEFAULT);p.setColor(Color.rgb(28,28,28));c.drawText("Tape",brandX+dp(31),h-dp(34),p);p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(5));p.setLetterSpacing(.38f);p.setColor(Color.rgb(90,88,83));c.drawText("LAUNCHER",w/2f,h-dp(23),p);p.setLetterSpacing(0);p.setTextSize(dp(5));p.setColor(Color.rgb(105,102,96));c.drawText("TYPE I  •  NORMAL POSITION  •  120 MIN",w/2f,h-dp(11),p);p.setTextAlign(Paint.Align.LEFT);
            for(float sx:new float[]{dp(16),w-dp(16)})for(float sy:new float[]{dp(15),h-dp(15)})drawScrew(c,sx,sy);
        }
        private void drawAmoledCassette(Canvas c){c.drawColor(Color.BLACK);float w=getWidth(),h=getHeight(),leftX=dp(175),discX=dp(430),cy=dp(165),leftR=dp(31),discR=Math.min(dp(112),h*.315f);p.setStyle(Paint.Style.FILL);
            p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("cursive",Typeface.ITALIC));p.setTextSize(dp(22));p.setColor(Color.WHITE);c.drawText(fitText(track,p,dp(235)),dp(245),dp(51),p);p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(9));p.setColor(Color.rgb(165,165,170));c.drawText(fitText(artist,p,dp(220)),dp(245),dp(71),p);
            p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setColor(Color.rgb(75,75,80));c.drawCircle(leftX,cy,leftR,p);p.setStrokeWidth(dp(1));for(int i=1;i<5;i++){p.setColor(Color.rgb(35+i*7,35+i*7,39+i*7));c.drawCircle(leftX,cy,leftR*i/5f,p);}float angle=player!=null?(player.getTime()%4200L)/4200f*360f:0f;p.setStrokeWidth(dp(3));p.setColor(BLUE);double la=Math.toRadians(angle);c.drawLine(leftX,cy,leftX+(float)Math.cos(la)*leftR*.82f,cy+(float)Math.sin(la)*leftR*.82f,p);
            p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(discX,cy,discR,Color.rgb(42,42,46),Color.rgb(5,5,7),Shader.TileMode.CLAMP));c.drawCircle(discX,cy,discR,p);p.setShader(null);p.setStyle(Paint.Style.STROKE);for(int i=1;i<18;i++){p.setStrokeWidth(dp(1));p.setColor(i%3==0?Color.rgb(58,58,62):Color.rgb(31,31,34));c.drawCircle(discX,cy,discR*i/18f,p);}p.setStrokeWidth(dp(5));p.setColor(Color.rgb(45,45,50));c.drawCircle(discX,cy,discR+dp(7),p);float ratio=player!=null&&player.getLength()>0?Math.max(0f,Math.min(1f,player.getTime()/(float)player.getLength())):0f;p.setColor(BLUE);p.setStrokeCap(Paint.Cap.ROUND);c.drawArc(new RectF(discX-discR-dp(7),cy-discR-dp(7),discX+discR+dp(7),cy+discR+dp(7)),-90,ratio*360f,false,p);p.setStrokeCap(Paint.Cap.BUTT);p.setStrokeWidth(dp(4));p.setColor(Color.WHITE);double a=Math.toRadians(angle-90);c.drawLine(discX+(float)Math.cos(a)*discR*.55f,cy+(float)Math.sin(a)*discR*.55f,discX+(float)Math.cos(a)*discR*.9f,cy+(float)Math.sin(a)*discR*.9f,p);p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(18,18,20));c.drawCircle(discX,cy,dp(18),p);p.setColor(BLUE);c.drawCircle(discX,cy,dp(4),p);
            p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(8));p.setColor(Color.rgb(170,170,175));c.drawText(formatTime(player==null?0:player.getTime())+"  /  "+formatTime(player==null?0:player.getLength()),dp(246),dp(151),p);
            android.graphics.Path base=new android.graphics.Path();base.moveTo(dp(155),h-dp(62));base.lineTo(dp(485),h-dp(62));base.lineTo(dp(510),h);base.lineTo(dp(130),h);base.close();p.setColor(Color.rgb(14,14,16));p.setShadowLayer(dp(5),0,-dp(2),0xaa000000);c.drawPath(base,p);p.clearShadowLayer();p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(16));p.setColor(Color.WHITE);c.drawText("MIXTape",w/2f,h-dp(29),p);p.setTextSize(dp(6));p.setLetterSpacing(.35f);p.setColor(BLUE);c.drawText("LAUNCHER",w/2f,h-dp(14),p);p.setLetterSpacing(0);p.setTextAlign(Paint.Align.LEFT);
        }
        private void drawReel(Canvas c,float x,float y,float r,float angle){p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(18,18,19));p.setShadowLayer(dp(3),0,dp(2),0x88000000);c.drawCircle(x,y,r+dp(7),p);p.clearShadowLayer();p.setShader(new RadialGradient(x-dp(5),y-dp(5),r+dp(2),Color.rgb(225,223,214),Color.rgb(55,55,56),Shader.TileMode.CLAMP));c.drawCircle(x,y,r+dp(2),p);p.setShader(null);p.setColor(Color.rgb(10,10,11));c.drawCircle(x,y,r*.67f,p);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.SQUARE);p.setStrokeWidth(dp(5));p.setColor(Color.rgb(226,224,215));for(int i=0;i<10;i++){double q=Math.toRadians(i*36+angle);c.drawLine(x+(float)Math.cos(q)*r*.43f,y+(float)Math.sin(q)*r*.43f,x+(float)Math.cos(q)*r*.73f,y+(float)Math.sin(q)*r*.73f,p);}p.setStrokeCap(Paint.Cap.BUTT);p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,dp(8),Color.rgb(80,80,82),Color.rgb(5,5,6),Shader.TileMode.CLAMP));c.drawCircle(x,y,dp(8),p);p.setShader(null);}
        @Override public boolean onTouchEvent(MotionEvent e){float seekLeft=getWidth()/2f-dp(150),seekRight=getWidth()/2f+dp(150),seekY=dp(239);if(e.getAction()==MotionEvent.ACTION_DOWN&&Math.abs(e.getY()-seekY)<=dp(18)&&e.getX()>=seekLeft-dp(10)&&e.getX()<=seekRight+dp(10)){seeking=true;swipeBlocked=true;}if(seeking&&(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE||e.getAction()==MotionEvent.ACTION_UP)){if(player!=null&&player.getLength()>0)player.setPosition(Math.max(0f,Math.min(1f,(e.getX()-seekLeft)/(seekRight-seekLeft))));invalidate();if(e.getAction()==MotionEvent.ACTION_UP)seeking=false;return true;}if(e.getAction()==MotionEvent.ACTION_CANCEL)seeking=false;return true;}
        private void drawIvoryCassette(Canvas c){
            float outerW=getWidth(),outerH=getHeight(),h=outerH-dp(8),w=Math.min(outerW-dp(12),h*1.58f),x0=(outerW-w)/2f;c.drawColor(BG);c.save();c.translate(x0,dp(4));float s=Math.min(w,h);
            RectF body=new RectF(dp(3),dp(3),w-dp(3),h-dp(3));p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,0,h,Color.rgb(244,242,229),Color.rgb(211,209,196),Shader.TileMode.CLAMP));p.setShadowLayer(dp(6),0,dp(3),0x99000000);c.drawRoundRect(body,dp(8),dp(8),p);p.clearShadowLayer();p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.rgb(35,35,34));c.drawRoundRect(body,dp(8),dp(8),p);
            p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(30,30,30));p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(18));c.drawText("A",dp(34),dp(34),p);
            p.setTextAlign(Paint.Align.CENTER);p.setTypeface(Typeface.create("cursive",Typeface.ITALIC));p.setTextSize(dp(22));p.setColor(Color.rgb(22,22,22));c.drawText(fitText(track,p,w-dp(120)),w/2f,dp(61),p);p.setTypeface(Typeface.create("calibri",Typeface.NORMAL));p.setTextSize(dp(8));c.drawText(fitText(artist,p,w-dp(180)),w/2f,dp(80),p);p.setTextAlign(Paint.Align.LEFT);
            float cy=h*.49f;p.setColor(Color.rgb(30,30,30));p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(13));c.drawText("MIXTAPE",w/2f,cy+dp(57),p);p.setTextSize(dp(8));c.drawText(library.size()+" SONGS",w/2f,cy+dp(70),p);p.setTextSize(dp(6));p.setTypeface(Typeface.DEFAULT);c.drawText("TYPE IV  METAL  |  HIGH OUTPUT  |  BEATS EQ",w/2f,cy+dp(82),p);p.setTextAlign(Paint.Align.LEFT);
            android.graphics.Path shelf=new android.graphics.Path();shelf.moveTo(w*.25f,h*.76f);shelf.lineTo(w*.75f,h*.76f);shelf.lineTo(w*.82f,h-dp(3));shelf.lineTo(w*.18f,h-dp(3));shelf.close();p.setColor(Color.rgb(232,230,217));p.setShadowLayer(dp(5),0,-dp(2),0x55000000);c.drawPath(shelf,p);p.clearShadowLayer();p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(Color.rgb(155,154,145));c.drawPath(shelf,p);p.setStyle(Paint.Style.FILL);
            for(float x:new float[]{dp(12),w-dp(12)})for(float y:new float[]{dp(12),h-dp(12)})drawScrew(c,x,y);c.restore();
        }
        private void drawLegacyCassette(Canvas c){float outerW=getWidth(),outerH=getHeight(),h=outerH-dp(8),w=Math.min(outerW-dp(12),h*1.58f),x0=(outerW-w)/2f;c.drawColor(Color.rgb(12,13,15));c.save();c.translate(x0,dp(4));float s=Math.min(w,h);RectF body=new RectF(dp(3),dp(3),w-dp(3),h-dp(3));p.setStyle(Paint.Style.FILL);p.setShader(new LinearGradient(0,0,0,h,Color.rgb(70,72,76),Color.rgb(20,21,24),Shader.TileMode.CLAMP));p.setShadowLayer(dp(5),0,dp(3),0x66000000);c.drawRoundRect(body,dp(7),dp(7),p);p.clearShadowLayer();p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.rgb(8,8,10));c.drawRoundRect(body,dp(7),dp(7),p);
            RectF label=new RectF(dp(18),dp(16),w-dp(18),h*.31f);p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(245,241,229));p.setShadowLayer(dp(2),0,dp(1),0x88000000);c.drawRoundRect(label,dp(3),dp(3),p);p.clearShadowLayer();float brandRight=label.left+dp(82),textLeft=brandRight+dp(12),textRight=label.right-dp(12);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(getResources().getDisplayMetrics().density*9f);p.setColor(PINK);String albumBrand=album.length()==0?"UNKNOWN ALBUM":album;int albumCut=Math.max(1,p.breakText(albumBrand,true,dp(68),null));String albumLine1=albumBrand.substring(0,albumCut).trim(),albumLine2=albumCut<albumBrand.length()?fitText(albumBrand.substring(albumCut).trim(),p,dp(68)):"";c.drawText(albumLine1,label.left+dp(8),label.top+dp(25),p);if(albumLine2.length()>0)c.drawText(albumLine2,label.left+dp(8),label.top+dp(42),p);p.setStrokeWidth(dp(1));c.drawLine(textLeft,label.top+dp(30),textRight,label.top+dp(30),p);c.drawLine(textLeft,label.top+dp(52),textRight,label.top+dp(52),p);p.setTypeface(Typeface.create("cursive",Typeface.ITALIC));p.setTextSize(getResources().getDisplayMetrics().density*12f);p.setColor(BLUE);String shown=fitText(track,p,textRight-textLeft);c.drawText(shown,textLeft,label.top+dp(27),p);p.setTypeface(Typeface.create("calibri",Typeface.BOLD));p.setTextSize(getResources().getDisplayMetrics().density*7.5f);p.setColor(Color.rgb(45,45,45));String detail=fitText(artist,p,textRight-textLeft-dp(90));c.drawText(detail,textLeft,label.top+dp(48),p);p.setTextSize(getResources().getDisplayMetrics().density*7f);p.setColor(PINK);p.setTextAlign(Paint.Align.RIGHT);c.drawText(library.size()+" TRACKS",textRight,label.top+dp(48),p);p.setTextAlign(Paint.Align.LEFT);p.setColor(PINK);c.drawRect(label.left,label.bottom-dp(18),label.right,label.bottom,p);
            RectF window=new RectF(dp(28),h*.36f,w-dp(28),h*.72f);p.setShader(new LinearGradient(0,window.top,0,window.bottom,Color.rgb(18,19,22),Color.rgb(4,4,5),Shader.TileMode.CLAMP));c.drawRoundRect(window,dp(4),dp(4),p);p.setShader(null);float cy=window.centerY(),r=s*.115f,left=w*.32f,right=w*.68f;p.setColor(Color.rgb(80,42,34));c.drawCircle(left,cy,r*1.42f,p);c.drawCircle(right,cy,r*1.42f,p);p.setColor(Color.rgb(28,12,10));c.drawRect(left,cy-r*.7f,right,cy+r*.7f,p);drawReel(c,left,cy,r);drawReel(c,right,cy,r);
            RectF lower=new RectF(w*.22f,h*.77f,w*.78f,h*.91f);p.setColor(Color.rgb(38,39,43));c.drawRoundRect(lower,dp(2),dp(2),p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(Color.rgb(120,122,126));c.drawRoundRect(lower,dp(2),dp(2),p);p.setStyle(Paint.Style.FILL);for(float x:new float[]{dp(11),w-dp(11)})for(float y:new float[]{dp(11),h-dp(11)})drawScrew(c,x,y);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(6));p.setColor(Color.rgb(205,205,205));c.drawText("C60  HIGH OUTPUT",dp(20),h*.95f,p);c.restore();
        }
        private void drawReel(Canvas c,float x,float y,float r){p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,r,Color.WHITE,Color.rgb(105,108,112),Shader.TileMode.CLAMP));c.drawCircle(x,y,r,p);p.setShader(null);p.setColor(Color.rgb(14,14,16));c.drawCircle(x,y,r*.72f,p);p.setColor(Color.rgb(205,208,210));c.drawCircle(x,y,r*.43f,p);float a=player!=null&&player.isPlaying()?(System.currentTimeMillis()%1600)/1600f*360f:0;p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(3));p.setColor(Color.rgb(20,20,22));for(int i=0;i<6;i++){double q=Math.toRadians(a+i*60);c.drawLine(x+(float)Math.cos(q)*r*.45f,y+(float)Math.sin(q)*r*.45f,x+(float)Math.cos(q)*r*.68f,y+(float)Math.sin(q)*r*.68f,p);}p.setStyle(Paint.Style.FILL);p.setColor(BLUE);c.drawCircle(x,y,dp(2),p);}
        private void drawScrew(Canvas c,float x,float y){p.setStyle(Paint.Style.FILL);p.setShader(new RadialGradient(x,y,dp(5),Color.rgb(150,152,156),Color.rgb(20,20,22),Shader.TileMode.CLAMP));c.drawCircle(x,y,dp(5),p);p.setShader(null);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(Color.BLACK);c.drawLine(x-dp(3),y,x+dp(3),y,p);c.drawLine(x,y-dp(3),x,y+dp(3),p);}
        private String fitText(String value,Paint paint,float max){String s=value==null?"":value;while(s.length()>4&&paint.measureText(s)>max)s=s.substring(0,s.length()-2);return s.equals(value)?s:s+"...";}
    }

    private final class ProEqBankView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final float[] gains;private int active=-1;private float preamp;
        ProEqBankView(Context c){super(c);if(equalizer==null)equalizer=MediaPlayer.Equalizer.create();int n=Math.min(10,MediaPlayer.Equalizer.getBandCount());gains=new float[n];for(int i=0;i<n;i++)gains[i]=equalizer.getAmp(i);preamp=equalizer.getPreAmp();setBackgroundColor(BG);setContentDescription(activeCustom>=0?"Editable professional ten band equalizer":"Locked factory equalizer preset. Select a custom slot to edit.");}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),top=dp(35),bottom=h-dp(39),column=w/Math.max(1,gains.length);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);
            p.setColor(Color.rgb(45,45,50));p.setStrokeWidth(dp(1));float zero=(top+bottom)/2f;c.drawLine(0,zero,w,zero,p);p.setTextSize(dp(4));p.setColor(MUTED);p.setTextAlign(Paint.Align.LEFT);c.drawText("+12",0,top+dp(2),p);c.drawText("0",0,zero+dp(2),p);c.drawText("−12",0,bottom+dp(2),p);
            for(int i=0;i<gains.length;i++){float x=column*(i+.5f),gain=Math.max(-12f,Math.min(12f,gains[i])),y=bottom-(gain+12f)/24f*(bottom-top);p.setStrokeWidth(dp(2));p.setColor(LINE);c.drawLine(x,top,x,bottom,p);for(int t=0;t<5;t++){float ty=top+(bottom-top)*t/4f;p.setStrokeWidth(dp(1));c.drawLine(x-dp(3),ty,x+dp(3),ty,p);}p.setStrokeWidth(dp(3));p.setColor(ORANGE);c.drawLine(x,zero,x,y,p);p.setStyle(Paint.Style.FILL);c.drawCircle(x,y,dp(6),p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(SURFACE);c.drawCircle(x,y,dp(8),p);p.setStyle(Paint.Style.FILL);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(6));p.setColor(WHITE);c.drawText(String.format(Locale.US,"%+.1f",gain),x,dp(18),p);p.setTextSize(dp(5));p.setColor(MUTED);c.drawText(formatFrequency(MediaPlayer.Equalizer.getBandFrequency(i)),x,h-dp(18),p);}
            p.setTextAlign(Paint.Align.RIGHT);p.setTextSize(dp(5));p.setColor(MUTED);c.drawText(String.format(Locale.US,"PREAMP %+.1f dB",preamp),w-dp(2),h-dp(3),p);p.setTextAlign(Paint.Align.LEFT);
        }
        @Override public boolean onTouchEvent(MotionEvent e){if(activeCustom<0)return false;if(e.getAction()==MotionEvent.ACTION_DOWN){swipeBlocked=true;active=Math.max(0,Math.min(gains.length-1,(int)(e.getX()/(getWidth()/(float)gains.length))));setGain(e.getY());return true;}if(e.getAction()==MotionEvent.ACTION_MOVE&&active>=0){setGain(e.getY());return true;}if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL){active=-1;return true;}return true;}
        private void setGain(float touchY){if(active<0||activeCustom<0)return;float top=dp(35),bottom=getHeight()-dp(39);float gain=12f-(touchY-top)/Math.max(1f,bottom-top)*24f;gain=Math.round(Math.max(-12f,Math.min(12f,gain))*2f)/2f;gains[active]=gain;equalizer.setAmp(active,gain);float max=0;for(float g:gains)max=Math.max(max,g);preamp=-Math.max(0f,max-1.5f);equalizer.setPreAmp(preamp);android.content.SharedPreferences.Editor edit=getSharedPreferences("mixtape_eq",MODE_PRIVATE).edit();for(int i=0;i<gains.length;i++)edit.putFloat("custom_"+activeCustom+"_band_"+i,gains[i]);edit.putFloat("custom_"+activeCustom+"_preamp",preamp).apply();if(eqEnabled)player.setEqualizer(equalizer);setContentDescription(formatFrequency(MediaPlayer.Equalizer.getBandFrequency(active))+" at "+String.format(Locale.US,"%+.1f decibels",gain));invalidate();}
    }

    private final class ToneCurveView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private final float[] values=new float[4];private int active=-1;
        private final String[] left={"WARM","DEEP","VOCAL","SOFT"},right={"DEFINED","PUNCHY","SPACIOUS","BRIGHT"},range={"31–125 Hz","250–500 Hz","1–4 kHz","8–16 kHz"};
        ToneCurveView(Context c){super(c);setContentDescription("Four-band sound character equalizer");setBackgroundColor(Color.rgb(238,237,232));int bands=MediaPlayer.Equalizer.getBandCount();for(int row=0;row<4;row++){int a=row==0?0:row==1?2:row==2?4:7,b=row==0?2:row==1?4:row==2?7:bands;float sum=0;int n=0;for(int i=a;i<b&&i<bands;i++){sum+=equalizer==null?0:equalizer.getAmp(i);n++;}values[row]=Math.max(.08f,Math.min(.92f,.5f+(n==0?0:sum/n)/24f));}}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight(),x1=dp(92),x2=w-dp(102);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextSize(dp(7));
            android.graphics.Path ribbon=new android.graphics.Path();for(int i=0;i<4;i++){float y=dp(30)+i*(h-dp(48))/3f,x=x1+(x2-x1)*values[i];if(i==0)ribbon.moveTo(x,y);else ribbon.lineTo(x,y);}p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(18));p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeJoin(Paint.Join.ROUND);p.setColor(Color.WHITE);p.setShadowLayer(dp(5),0,dp(2),0x22000000);c.drawPath(ribbon,p);p.clearShadowLayer();p.setStrokeCap(Paint.Cap.BUTT);p.setStyle(Paint.Style.FILL);
            for(int i=0;i<4;i++){float y=dp(30)+i*(h-dp(48))/3f;p.setColor(Color.rgb(45,45,45));p.setStrokeWidth(dp(1));c.drawLine(x1,y,x2,y,p);for(int j=0;j<5;j++){float tx=x1+(x2-x1)*j/4f;c.drawCircle(tx,y,dp(j==2?2:1),p);}float x=x1+(x2-x1)*values[i];p.setColor(BLUE);c.drawCircle(x,y,dp(7),p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(2));p.setColor(Color.WHITE);c.drawCircle(x,y,dp(9),p);p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(30,30,30));p.setTextAlign(Paint.Align.LEFT);c.drawText(left[i],dp(2),y+dp(2),p);p.setTextAlign(Paint.Align.RIGHT);c.drawText(right[i],w-dp(2),y+dp(2),p);p.setTextSize(dp(5));p.setColor(Color.rgb(85,85,82));p.setTextAlign(Paint.Align.CENTER);c.drawText(range[i]+"   "+String.format(Locale.US,"%+.1f dB",(values[i]-.5f)*24f),w/2f,y-dp(7),p);p.setTextSize(dp(4));c.drawText("−12                         0                        +12",w/2f,y+dp(12),p);p.setTextSize(dp(7));}p.setTextAlign(Paint.Align.LEFT);
        }
        @Override public boolean onTouchEvent(MotionEvent e){float h=getHeight();if(e.getAction()==MotionEvent.ACTION_DOWN){swipeBlocked=true;active=Math.max(0,Math.min(3,Math.round((e.getY()-dp(30))/((h-dp(48))/3f))));update(e.getX());return true;}if(e.getAction()==MotionEvent.ACTION_MOVE&&active>=0){update(e.getX());return true;}if(e.getAction()==MotionEvent.ACTION_UP||e.getAction()==MotionEvent.ACTION_CANCEL){active=-1;return true;}return true;}
        private void update(float touchX){if(active<0)return;if(equalizer==null)equalizer=MediaPlayer.Equalizer.create();float x1=dp(92),x2=getWidth()-dp(102);values[active]=Math.max(0f,Math.min(1f,(touchX-x1)/(x2-x1)));float gain=(values[active]-.5f)*24f;int bands=MediaPlayer.Equalizer.getBandCount(),a=active==0?0:active==1?2:active==2?4:7,b=active==0?2:active==1?4:active==2?7:bands;for(int i=a;i<b&&i<bands;i++)equalizer.setAmp(i,gain);float maxGain=0;for(int i=0;i<bands;i++)maxGain=Math.max(maxGain,equalizer.getAmp(i));equalizer.setPreAmp(-Math.max(0f,maxGain-1.5f));eqProfile="CUSTOM";if(eqEnabled)player.setEqualizer(equalizer);invalidate();}
    }

    private final class InlaySpineView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        InlaySpineView(Context c){super(c);setContentDescription("MIXTAPE cassette library catalog spine");}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();p.setColor(Color.rgb(70,70,75));p.setStrokeWidth(dp(1));c.drawLine(dp(3),0,dp(3),h,p);
            c.save();c.rotate(-90,w/2f,h/2f);p.setTypeface(Typeface.DEFAULT);p.setTextSize(dp(8));p.setTextAlign(Paint.Align.CENTER);p.setColor(Color.WHITE);c.drawText("MIXTAPE LAUNCHER  •  SONG CATALOG",w/2f,h/2f-dp(8),p);c.restore();
            p.setColor(Color.rgb(105,105,110));float top=h-dp(82);for(int i=0;i<18;i++){float x=dp(10)+i*dp(1);float thick=(i%4==0||i%7==0)?dp(2):dp(1);p.setStrokeWidth(thick);c.drawLine(x,top,x,h-dp(8),p);}p.setColor(MUTED);p.setTextSize(dp(5));p.setTextAlign(Paint.Align.CENTER);c.drawText("0 21400 01332 8",w/2f,h-dp(2),p);p.setTextAlign(Paint.Align.LEFT);
        }
    }

    private final class RetroVuMeterView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);private float shown=.02f,peakHold=.02f;private long peakAt;
        RetroVuMeterView(Context c){super(c);setContentDescription("Live retro amplifier VU meter");setLayerType(View.LAYER_TYPE_SOFTWARE,null);}
        @Override protected void onDraw(Canvas c){super.onDraw(c);float w=getWidth(),h=getHeight();
            p.setStyle(Paint.Style.FILL);p.setColor(Color.rgb(238,237,232));c.drawRect(0,0,w,h,p);p.setStyle(Paint.Style.STROKE);p.setStrokeWidth(dp(1));p.setColor(Color.rgb(175,175,170));c.drawRect(dp(1),dp(1),w-dp(1),h-dp(1),p);p.setStyle(Paint.Style.FILL);
            RectF face=new RectF(dp(7),dp(8),w-dp(7),h-dp(8));p.setColor(Color.rgb(238,237,232));c.drawRect(face,p);
            float raw=.01f;if(player!=null&&player.isPlaying()&&waveformPeaks.length>0){int i=Math.max(0,Math.min(waveformPeaks.length-1,(int)(player.getPosition()*(waveformPeaks.length-1))));for(int j=Math.max(0,i-2);j<=Math.min(waveformPeaks.length-1,i+2);j++)raw=Math.max(raw,waveformPeaks[j]);raw=Math.min(1f,raw*1.12f);}shown+= (raw-shown)*(raw>shown?.58f:.075f);long now=System.currentTimeMillis();if(shown>=peakHold){peakHold=shown;peakAt=now;}else if(now-peakAt>900)peakHold=Math.max(shown,peakHold-.018f);
            float pivotX=w/2f,pivotY=h-dp(27),length=h-dp(69);p.setTypeface(Typeface.DEFAULT_BOLD);p.setTextAlign(Paint.Align.CENTER);p.setTextSize(dp(5));String[] marks={"-20","-10","-7","-3","0","+3"};
            for(int i=0;i<11;i++){float x=dp(12)+(w-dp(24))*i/10f,top=dp(38);boolean major=i%2==0;p.setColor(i>8?BLUE:Color.rgb(45,45,45));p.setStrokeWidth(major?dp(2):dp(1));c.drawLine(x,top,x,top+dp(major?10:6),p);if(major){p.setTextSize(dp(4));c.drawText(marks[i/2],x,top-dp(4),p);}}
            double angle=Math.toRadians(-12+shown*24);float tipX=pivotX+(float)Math.sin(angle)*length,tipY=pivotY-(float)Math.cos(angle)*length;p.setColor(BLUE);p.setStrokeWidth(dp(2));c.drawLine(pivotX,pivotY,tipX,tipY,p);double peakAngle=Math.toRadians(-12+peakHold*24);float px=pivotX+(float)Math.sin(peakAngle)*(length+dp(3)),py=pivotY-(float)Math.cos(peakAngle)*(length+dp(3));p.setColor(Color.rgb(30,30,30));p.setStrokeWidth(dp(2));c.drawCircle(px,py,dp(2),p);p.setStyle(Paint.Style.FILL);p.setColor(BLUE);c.drawCircle(pivotX,pivotY,dp(6),p);p.setColor(Color.rgb(30,30,30));c.drawCircle(pivotX,pivotY,dp(2),p);
            float db=20f*(float)Math.log10(Math.max(.001f,shown));p.setTypeface(Typeface.DEFAULT_BOLD);p.setColor(Color.rgb(30,30,30));p.setTextSize(dp(8));c.drawText("VU",w/2f,dp(24),p);p.setTextSize(dp(6));c.drawText(String.format(Locale.US,"%+.1f dB",db),w/2f,h-dp(18),p);p.setTextSize(dp(5));p.setColor(Color.rgb(80,80,78));c.drawText("PROGRAM  •  PEAK HOLD",w/2f,h-dp(8),p);p.setTextAlign(Paint.Align.LEFT);
        }
    }

    private final class WaveformView extends View {
        private final Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean cassetteStrip,simpleProgress;
        WaveformView(Context c){super(c);setBackgroundColor(Color.TRANSPARENT);setClickable(true);setContentDescription("Interactive track waveform. Drag to seek.");}
        void setCassetteStrip(boolean value){cassetteStrip=value;setBackgroundColor(value?PINK:Color.TRANSPARENT);setContentDescription(value?"Cassette song scroll bar. Drag to seek.":"Interactive track waveform. Drag to seek.");}
        void setSimpleProgress(boolean value){simpleProgress=value;if(value)setContentDescription("Track progress. Drag to seek.");}
        @Override protected void onDraw(Canvas c){
            super.onDraw(c); float w=getWidth(),h=getHeight(),mid=h*.5f;
            long len=player==null?0:player.getLength(),pos=player==null?0:player.getTime();
            float ratio=len>0?Math.max(0f,Math.min(1f,pos/(float)len)):0f;
            if(simpleProgress){float start=dp(5),end=w-dp(5);p.setStrokeCap(Paint.Cap.ROUND);p.setStrokeWidth(dp(2));p.setColor(Color.rgb(155,155,151));c.drawLine(start,mid,end,mid,p);float cursor=start+(end-start)*ratio;p.setColor(BLUE);p.setStrokeWidth(dp(3));c.drawLine(start,mid,cursor,mid,p);float radius=player!=null&&player.isPlaying()?3f+(float)Math.sin(System.currentTimeMillis()/130.0)*.6f:3f;c.drawCircle(cursor,mid,dp(Math.max(2,Math.round(radius))),p);p.setStrokeCap(Paint.Cap.BUTT);return;}
            float[] peaks=waveformPeaks;p.setStrokeWidth(Math.max(dp(1),w/(peaks.length*2.5f)));
            for(int i=0;i<peaks.length;i++){float x=dp(3)+(w-dp(6))*i/(peaks.length-1f);float amp=Math.max(dp(2),peaks[i]*(h*.43f));p.setColor(i/(float)peaks.length<=ratio?(cassetteStrip?Color.rgb(35,35,38):BLUE):(cassetteStrip?Color.WHITE:Color.rgb(170,170,170)));c.drawLine(x,mid-amp,x,mid+amp,p);}
            p.setColor(cassetteStrip?Color.rgb(35,35,38):BLUE);p.setStrokeWidth(dp(2));float cursor=w*ratio;c.drawLine(cursor,dp(1),cursor,h-dp(1),p);if(player!=null&&player.isPlaying()){float pulse=2f+(float)Math.sin(System.currentTimeMillis()/120.0)*.7f;c.drawCircle(cursor,mid,dp(Math.max(1,Math.round(pulse))),p);}
        }
        @Override public boolean onTouchEvent(MotionEvent e){
            if(e.getAction()==MotionEvent.ACTION_DOWN||e.getAction()==MotionEvent.ACTION_MOVE||e.getAction()==MotionEvent.ACTION_UP){long len=player==null?0:player.getLength();if(len>0){float ratio=Math.max(0f,Math.min(1f,e.getX()/Math.max(1f,getWidth())));player.setPosition(ratio);invalidate();}return true;}return super.onTouchEvent(e);
        }
    }
}
