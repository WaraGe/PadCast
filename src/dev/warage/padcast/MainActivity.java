package dev.warage.padcast;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.view.*;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;

public final class MainActivity extends Activity implements SurfaceHolder.Callback {
  private static final int BG = 0xff090d1b,
      CARD = 0xff141c30,
      LINE = 0xff27344d,
      WHITE = 0xfff2f6ff,
      SOFT = 0xffabbad4,
      MINT = 0xff65e6cf,
      VIOLET = 0xffbaa6ff;
  private FrameLayout root, stage, screen;
  private SurfaceView surface;
  private View controls;
  private TextView stats, mute;
  private SharedPreferences prefs;
  private Receiver receiver;
  private InetAddress address;
  private String key, state = "idle", detail = "";
  private int tab, seq, vw = 16, vh = 9, selected;
  private boolean playing, muted, ko, ready;
  private final Handler handler = new Handler(Looper.getMainLooper());
  private final Runnable hide =
      () -> {
        if (controls != null) controls.setVisibility(View.GONE);
      };
  private final SecureRandom random = new SecureRandom();

  private String t(String kr, String en) {
    return ko ? kr : en;
  }

  private int dp(int n) {
    return Math.round(n * getResources().getDisplayMetrics().density);
  }

  private LinearLayout.LayoutParams lp(int w, int h) {
    return new LinearLayout.LayoutParams(w, h);
  }

  private GradientDrawable shape(int color, int radius, int border) {
    GradientDrawable d = new GradientDrawable();
    d.setColor(color);
    d.setCornerRadius(dp(radius));
    if (border != 0) d.setStroke(dp(1), border);
    return d;
  }

  private void pad(View v, int x, int y) {
    v.setPadding(dp(x), dp(y), dp(x), dp(y));
  }

  private LinearLayout box(boolean row) {
    LinearLayout v = new LinearLayout(this);
    v.setOrientation(row ? 0 : 1);
    v.setGravity(Gravity.CENTER_VERTICAL);
    return v;
  }

  private LinearLayout card() {
    LinearLayout v = box(false);
    v.setBackground(shape(CARD, 24, LINE));
    pad(v, 20, 20);
    return v;
  }

  private void gap(LinearLayout parent, int n) {
    View space = new View(this);
    parent.addView(space, lp(dp(n), dp(n)));
  }

  private TextView text(String s, int sp, int color, boolean bold) {
    TextView v = new TextView(this);
    v.setText(s);
    v.setTextColor(color);
    v.setTextSize(sp);
    v.setTypeface(Typeface.create("sans-serif" + (bold ? "-medium" : ""), Typeface.NORMAL));
    v.setLineSpacing(dp(2), 1.03f);
    v.setIncludeFontPadding(false);
    return v;
  }

  private TextView button(String label, boolean primary, View.OnClickListener listener) {
    TextView v = text(label, 15, primary ? BG : WHITE, true);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(50));
    pad(v, 12, 11);
    v.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x406887ff),
            shape(primary ? MINT : 0xff222e47, 16, 0),
            null));
    v.setOnClickListener(listener);
    v.setFocusable(true);
    return v;
  }

  private void fill(LinearLayout row, View item) {
    row.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
  }

  private void line(LinearLayout v, String label, String message) {
    v.addView(text(label, 17, WHITE, true));
    gap(v, 7);
    v.addView(text(message, 14, SOFT, false));
    gap(v, 19);
  }

  private ImageView logo(int size) {
    ImageView v = new ImageView(this);
    v.setImageResource(R.drawable.orbit);
    v.setBackground(shape(BG, size / 4, 0));
    v.setClipToOutline(true);
    v.setLayoutParams(lp(dp(size), dp(size)));
    return v;
  }

  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    prefs = getSharedPreferences("pad", 0);
    muted = prefs.getBoolean("muted", false);
    ko = Locale.getDefault().getLanguage().equals("ko");
    root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);
    stage = new FrameLayout(this);
    root.addView(stage);
    surface = new SurfaceView(this);
    surface.getHolder().addCallback(this);
    stage.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    stage.setOnClickListener(
        v -> {
          if (playing) showControls();
        });
    screen = new FrameLayout(this);
    root.addView(screen);
    root.setOnApplyWindowInsetsListener(
        (v, in) -> {
          if (Build.VERSION.SDK_INT >= 30) {
            Insets i =
                in.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
            root.setPadding(i.left, i.top, i.right, i.bottom);
          }

          return in;
        });
    stage.addOnLayoutChangeListener(
        (v, l, top, r, b, ol, ot, or, ob) -> {
          if (r - l != or - ol || b - top != ob - ot) fit();
        });
    if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
    setContentView(root);
    home();
  }

  private java.util.List<InetAddress> addresses() {
    ArrayList<InetAddress> list = new ArrayList<>();
    try {
      ConnectivityManager cm = (ConnectivityManager) getSystemService(CONNECTIVITY_SERVICE);
      for (Network n : cm.getAllNetworks()) {
        NetworkCapabilities caps = cm.getNetworkCapabilities(n);
        if (caps == null
            || (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
        LinkProperties links = cm.getLinkProperties(n);
        if (links != null)
          for (LinkAddress a : links.getLinkAddresses()) {
            InetAddress ip = a.getAddress();
            if (ip instanceof Inet4Address && ip.isSiteLocalAddress() && !list.contains(ip))
              list.add(ip);
          }
      }
    } catch (RuntimeException ignored) {
    }
    return list;
  }

  private String url() {
    return "rtmp://" + address.getHostAddress() + ":1935/live/" + key;
  }

  private void start() {
    if (!ready) {
      toast(t("잠시 후 다시 시도하세요", "Try again shortly"));
      return;
    }
    java.util.List<InetAddress> ips = addresses();
    if (ips.isEmpty()) {
      state = "wifi";
      home();
      return;
    }
    address = ips.get(selected % ips.size());
    key = String.format(Locale.US, "%08d", random.nextInt(100000000));
    int id = ++seq;
    state = "starting";
    tab = 0;
    detail = "";
    receiver =
        new Receiver(
            address,
            key,
            surface.getHolder().getSurface(),
            muted,
            new Player.Events() {
              public void status(String s) {
                handler.post(
                    () -> {
                      if (id != seq) return;
                      state = s;
                      if (s.equals("playing")) {
                        playing = true;
                        playerScreen();
                        return;
                      }
                      if (s.equals("bind")) {
                        stop("bind");
                        return;
                      }
                      if (playing) {
                        playing = false;
                        tab = 0;
                        detail = "";
                      }
                      home();
                    });
              }

              public void size(int w, int h) {
                handler.post(
                    () -> {
                      if (id == seq) {
                        vw = w;
                        vh = h;
                        fit();
                      }
                    });
              }

              public void stats(int fps, long kbps) {
                handler.post(
                    () -> {
                      if (id != seq || !playing) return;
                      detail =
                          vw
                              + " × "
                              + vh
                              + "   ·   "
                              + fps
                              + " fps   ·   "
                              + String.format(Locale.US, "%.1f Mbps", kbps / 1000f);
                      stats.setText(detail);
                    });
              }
            });
    receiver.start();
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    home();
  }

  private void stop(String reason) {
    if (qrDialog != null) qrDialog.dismiss();
    seq++;
    if (receiver != null) receiver.shutdown();
    receiver = null;
    playing = false;
    key = null;
    state = reason;
    handler.removeCallbacks(hide);
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    if (!isFinishing()) home();
  }

  private void fit() {
    int w = stage.getWidth(), h = stage.getHeight();
    if (w < 1 || h < 1) return;
    float scale = Math.min(w / (float) vw, h / (float) vh);
    surface.setLayoutParams(
        new FrameLayout.LayoutParams(
            Math.round(vw * scale), Math.round(vh * scale), Gravity.CENTER));
  }

  private void toast(String message) {
    Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
  }

  private void copy(String value) {
    ClipboardManager cb = (ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
    ClipData data = ClipData.newPlainText("PadCast", value);
    PersistableBundle extras = new PersistableBundle();
    extras.putBoolean("android.content.extra.IS_SENSITIVE", true);
    data.getDescription().setExtras(extras);
    cb.setPrimaryClip(data);
    if (Build.VERSION.SDK_INT < 33) toast(t("복사했습니다", "Copied"));
  }

  private String status() {
    switch (state) {
      case "wifi":
        return t("Wi-Fi에 먼저 연결하세요", "Connect to Wi-Fi first");
      case "bind":
        return t("1935 포트를 열 수 없어요", "Cannot open port 1935");
      case "starting":
        return t("수신 준비 중", "Starting");
      case "connected":
        return t("영상 신호를 기다리는 중", "Waiting for video");
      case "key":
        return t("송신 키를 확인하세요", "Check the stream key");
      case "format":
        return t("H.264로 변경하세요", "Select H.264 on the sender");
      case "ended":
        return t("방송 종료 · 다시 연결 가능", "Stream ended · ready");
      case "retry":
        return t("연결 끊김 · 송신 앱을 확인하세요", "Connection lost · check sender");
      case "ready":
        return t("연결 대기 중", "Waiting for a stream");
      default:
        return t("수신 꺼짐", "Receiver off");
    }
  }

  private void home() {
    if (playing) return;
    if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null)
      getWindow().getInsetsController().show(WindowInsets.Type.systemBars());
    else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_VISIBLE);
    screen.removeAllViews();
    screen.setVisibility(View.VISIBLE);
    screen.setClickable(true);
    screen.setBackground(
        new GradientDrawable(
            GradientDrawable.Orientation.TL_BR, new int[] {0xff101b31, BG, 0xff100e24}));
    int width = getResources().getConfiguration().screenWidthDp;
    boolean wide = width >= 720;
    LinearLayout body = box(false);
    screen.addView(
        body, new FrameLayout.LayoutParams(width > 980 ? dp(960) : -1, -1, Gravity.CENTER));
    pad(body, wide ? 28 : 16, 12);
    LinearLayout bar = box(true);
    bar.addView(logo(44));
    gap(bar, 12);
    fill(bar, text("PadCast", 24, WHITE, true));
    TextView badge =
        text(receiver != null ? "●  ON" : "●  OFF", 12, receiver != null ? MINT : SOFT, true);
    pad(badge, 13, 8);
    badge.setBackground(shape(CARD, 18, LINE));
    bar.addView(badge);
    body.addView(bar);
    gap(body, 14);
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    LinearLayout content = box(false);
    scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
    if (tab == 0) {
      LinearLayout layout = box(wide);
      layout.setGravity(Gravity.TOP);
      content.addView(layout);
      LinearLayout left = card(), right = card();
      if (wide) {
        fill(layout, left);
        gap(layout, 16);
        fill(layout, right);
      } else {
        layout.addView(left);
        gap(layout, 14);
        layout.addView(right);
      }
      left.addView(text("SCREEN  /  RTMP", 12, MINT, true));
      gap(left, 12);
      left.addView(text(status(), 24, WHITE, true));
      gap(left, 12);
      if (receiver == null) {
        left.addView(
            text(
                t(
                    "아이폰 화면을 더 크게 보세요. 두 기기를 같은 Wi-Fi에 연결한 뒤 수신을 시작하세요.",
                    "View your phone on a bigger screen. Connect both devices to the same Wi-Fi."),
                16,
                SOFT,
                false));
        gap(left, 20);
        java.util.List<InetAddress> ips = addresses();
        if (!ips.isEmpty()) {
          TextView ip =
              text(
                  "LAN    "
                      + ips.get(selected % ips.size()).getHostAddress()
                      + (ips.size() > 1 ? "   ↻" : ""),
                  15,
                  VIOLET,
                  true);
          if (ips.size() > 1)
            ip.setOnClickListener(
                v -> {
                  selected++;
                  home();
                });
          left.addView(ip);
          gap(left, 16);
        }
        left.addView(button(t("수신 시작", "Start receiver"), true, v -> start()));
      } else {
        left.addView(text(t("스트림 키", "STREAM KEY"), 12, SOFT, true));
        gap(left, 6);
        left.addView(text(key.substring(0, 4) + "  " + key.substring(4), 32, MINT, true));
        gap(left, 10);
        TextView u = text(url(), 15, WHITE, false);
        u.setTextIsSelectable(true);
        left.addView(u);
        gap(left, 14);
        LinearLayout actions = box(true);
        fill(actions, button(t("주소 복사", "Copy URL"), false, v -> copy(url())));
        gap(actions, 9);
        fill(actions, button(t("QR 보기", "Show QR"), false, v -> qr()));
        left.addView(actions);
        gap(left, 10);
        left.addView(button(t("수신 종료", "Stop receiver"), true, v -> stop("idle")));
      }
      right.addView(text(t("아이폰 연결", "Connect iPhone"), 20, WHITE, true));
      gap(right, 18);
      line(
          right,
          t("01   송신 앱 열기", "01   Open a sender"),
          t(
              "Larix Screencaster 등 RTMP 화면 송신 앱에서 새 연결을 만드세요.",
              "Create a connection in an RTMP screen sender such as Larix Screencaster."));
      line(
          right,
          t("02   주소 입력", "02   Enter the URL"),
          t(
              "표시된 주소를 끝의 숫자까지 입력하세요. 영상은 H.264, 소리는 AAC를 선택하세요.",
              "Enter the complete URL, including the digits. Choose H.264 video and AAC audio."));
      line(
          right,
          t("03   방송 시작", "03   Start broadcasting"),
          t(
              "아이폰에서 화면 방송을 승인하면 자동으로 재생됩니다. AirPlay는 지원하지 않습니다.",
              "Approve the screen broadcast on iPhone. Playback starts automatically. AirPlay is"
                  + " not supported."));
      right.addView(
          text(
              t(
                  "신뢰하는 Wi-Fi에서만 사용하세요. RTMP 전송은 암호화되지 않습니다.",
                  "Use trusted Wi-Fi only. RTMP is unencrypted."),
              13,
              VIOLET,
              true));
    } else if (tab == 1) {
      LinearLayout c = card();
      content.addView(c);
      line(
          c,
          t("주소와 키를 따로 입력할 때", "Separate server and key fields"),
          receiver == null
              ? t("수신을 시작하면 서버 주소와 키가 여기에 표시됩니다.", "Start the receiver to see both fields.")
              : "rtmp://" + address.getHostAddress() + ":1935/live\n" + key);
      line(
          c,
          t("권장 송신 설정", "Sender settings"),
          "H.264 / AVC   ·   720p   ·   30 fps\n3–5 Mbps   ·   AAC-LC   ·   44.1 / 48 kHz");
      line(
          c,
          t("연결이 안 될 때", "Connection problems"),
          t(
              "아이폰의 로컬 네트워크 접근을 허용하고 두 기기가 같은 공유기에 연결됐는지 확인하세요. 게스트 Wi-Fi에서는 기기 간 통신이 차단될 수 있습니다.",
              "Allow Local Network on the iPhone. Use the same router and avoid guest isolation."));
      line(
          c,
          t("소리와 보호된 영상", "Audio and protected content"),
          t(
              "송신 앱과 콘텐츠에 따라 소리가 빠지거나 영상이 검게 보일 수 있습니다. 알림도 공유될 수 있으니 집중 모드를 권장합니다.",
              "Audio depends on the sender. Protected content may appear black. Enable Focus to"
                  + " hide notifications."));
      line(
          c,
          t("종료하기", "Disconnect"),
          t(
              "영상을 탭하면 조작 버튼이 나타납니다. 수신을 종료하거나 다른 앱으로 이동하면 주소와 키가 만료됩니다.",
              "Tap the video for controls. Stopping or leaving PadCast expires the key."));
    } else {
      LinearLayout c = card();
      content.addView(c);
      line(
          c,
          t("재생 설정", "Playback"),
          t(
              "화면 비율은 원본에 맞춥니다. 수신 중에는 화면이 켜져 있습니다.",
              "Video keeps its aspect ratio. The screen stays on during reception."));
      Switch sw = new Switch(this);
      sw.setText(t("소리 끄기", "Mute audio"));
      sw.setTextColor(WHITE);
      sw.setChecked(muted);
      sw.setMinHeight(dp(52));
      sw.setOnCheckedChangeListener((v, on) -> setMute(on));
      c.addView(sw);
      gap(c, 18);
      line(
          c,
          t("내 기기에서만", "Local playback"),
          t(
              "PadCast는 방송을 저장하거나 외부 서버로 전달하지 않습니다. 키가 노출되면 수신을 껐다가 다시 시작하세요.",
              "PadCast does not record or relay the stream. Restart the receiver to change the"
                  + " key."));
      c.addView(text("PadCast   0.1.0    /    WaraGe", 15, MINT, true));
      gap(c, 10);
      c.addView(text("QR  ·  ZXing Core 3.5.3  ·  Apache 2.0", 13, SOFT, false));
      gap(c, 10);
      c.addView(button(t("오픈소스 라이선스", "Open source license"), false, v -> license()));
    }
    gap(content, 12);
    gap(body, 10);
    LinearLayout nav = box(true);
    nav.setBackground(shape(CARD, 24, LINE));
    pad(nav, 6, 6);
    String[] labels =
        ko ? new String[] {"수신", "사용법", "설정"} : new String[] {"Cast", "Guide", "Settings"};
    for (int i = 0; i < 3; i++) {
      final int index = i;
      TextView v =
          button(
              labels[i],
              i == tab,
              x -> {
                tab = index;
                home();
              });
      v.setSelected(i == tab);
      fill(nav, v);
      if (i < 2) gap(nav, 5);
    }
    body.addView(nav);
  }

  private void license() {
    try (java.io.InputStream in = getAssets().open("ZXING-LICENSE.txt");
        Scanner s = new Scanner(in, "UTF-8")) {
      new AlertDialog.Builder(this)
          .setTitle("ZXing")
          .setMessage(s.useDelimiter("\\A").next())
          .setPositiveButton(android.R.string.ok, null)
          .show();
    } catch (Exception e) {
      toast("Apache License 2.0");
    }
  }

  private AlertDialog qrDialog;

  private void qr() {
    if (receiver == null) return;
    try {
      BitMatrix code =
          new com.google.zxing.qrcode.QRCodeWriter().encode(url(), BarcodeFormat.QR_CODE, 512, 512);
      Bitmap b = Bitmap.createBitmap(512, 512, Bitmap.Config.RGB_565);
      int[] px = new int[512 * 512];
      for (int y = 0; y < 512; y++)
        for (int x = 0; x < 512; x++) px[y * 512 + x] = code.get(x, y) ? BG : Color.WHITE;
      b.setPixels(px, 0, 512, 0, 0, 512, 512);
      ImageView iv = new ImageView(this);
      iv.setImageBitmap(b);
      iv.setAdjustViewBounds(true);
      iv.setMaxHeight(dp(290));
      qrDialog =
          new AlertDialog.Builder(this)
              .setTitle(t("RTMP 주소 · 텍스트 QR", "RTMP URL · text QR"))
              .setMessage(url())
              .setView(iv)
              .setPositiveButton(android.R.string.ok, null)
              .show();
    } catch (Exception e) {
      toast(t("주소를 직접 입력하세요", "Enter the address manually"));
    }
  }

  private void setMute(boolean value) {
    muted = value;
    prefs.edit().putBoolean("muted", value).apply();
    if (receiver != null) receiver.mute(value);
  }

  private void showControls() {
    controls.setVisibility(View.VISIBLE);
    handler.removeCallbacks(hide);
    handler.postDelayed(hide, 4200);
  }

  private void playerScreen() {
    if (qrDialog != null) qrDialog.dismiss();
    screen.removeAllViews();
    screen.setBackgroundColor(Color.TRANSPARENT);
    screen.setClickable(false);
    if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null) {
      WindowInsetsController controller = getWindow().getInsetsController();
      controller.setSystemBarsBehavior(
          WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE);
      controller.hide(WindowInsets.Type.systemBars());
    } else
      getWindow()
          .getDecorView()
          .setSystemUiVisibility(
              View.SYSTEM_UI_FLAG_FULLSCREEN
                  | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                  | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY);
    LinearLayout overlay = box(false);
    overlay.setBackground(shape(0xdd10192c, 22, LINE));
    pad(overlay, 12, 10);
    stats = text(detail.isEmpty() ? "LIVE   ·   PadCast" : detail, 13, MINT, true);
    stats.setGravity(Gravity.CENTER);
    overlay.addView(stats);
    gap(overlay, 9);
    LinearLayout bar = box(true);
    mute =
        button(
            muted ? t("소리 켜기", "Unmute") : t("음소거", "Mute"),
            false,
            v -> {
              setMute(!muted);
              mute.setText(muted ? t("소리 켜기", "Unmute") : t("음소거", "Mute"));
              showControls();
            });
    fill(bar, mute);
    gap(bar, 10);
    fill(bar, button(t("종료", "Stop"), true, v -> stop("idle")));
    overlay.addView(bar);
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(
            Math.min(dp(440), getResources().getDisplayMetrics().widthPixels - dp(24)),
            -2,
            Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
    p.bottomMargin = dp(18);
    screen.addView(overlay, p);
    controls = overlay;
    showControls();
    fit();
  }

  @Override
  public void onBackPressed() {
    if (receiver != null) stop("idle");
    else if (tab != 0) {
      tab = 0;
      home();
    } else super.onBackPressed();
  }

  @Override
  public void onConfigurationChanged(Configuration c) {
    super.onConfigurationChanged(c);
    if (playing) playerScreen();
    else home();
  }

  @Override
  protected void onStop() {
    if (qrDialog != null) qrDialog.dismiss();
    if (receiver != null) stop("idle");
    super.onStop();
  }

  public void surfaceCreated(SurfaceHolder h) {
    ready = true;
  }

  public void surfaceChanged(SurfaceHolder h, int f, int w, int height) {}

  public void surfaceDestroyed(SurfaceHolder h) {
    ready = false;
    if (receiver != null) stop("idle");
  }
}
