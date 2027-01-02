package dev.warage.padcast;

import android.app.*;
import android.content.*;
import android.content.res.Configuration;
import android.graphics.*;
import android.graphics.drawable.*;
import android.net.*;
import android.os.*;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.TtsSpan;
import android.view.*;
import android.view.accessibility.AccessibilityManager;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.*;
import com.google.zxing.*;
import com.google.zxing.common.BitMatrix;
import java.net.*;
import java.security.SecureRandom;
import java.util.*;

public final class MainActivity extends Activity implements SurfaceHolder.Callback {
  private static final int BG = 0xff090d1b,
      INK = 0xff1a2a45,
      LIGHT = 0xffe2ebff,
      SOFT = 0xff536682,
      ACCENT = 0xff30538b;
  private FrameLayout root, stage, screen;
  private GlassTabs navigation, connectionModes;
  private SurfaceView surface;
  private View controls;
  private int consumedControlKey = KeyEvent.KEYCODE_UNKNOWN;
  private TextView stats, mute, receiverStatus;
  private SharedPreferences prefs;
  private final ReceiverWorker sessions = new ReceiverWorker();
  private final Handler handler = new Handler(Looper.getMainLooper());
  private LanSelection.Binding binding;
  private ConnectivityManager.NetworkCallback networkWatcher;
  private final LanSelection lan = new LanSelection();
  private final Map<String, Boolean> guideExpanded = new HashMap<>();
  private final NetworkChecks networkChecks =
      new NetworkChecks(handler::postDelayed, handler::removeCallbacks, this::refreshNetwork);
  // A transient ConnectivityManager failure can return only part of the interface list.
  // Never interpret that partial snapshot as proof that an active binding disappeared.
  private boolean networkScanIncomplete;
  private boolean started;

  private void updateNetworkChecks() {
    boolean needed = started && !isFinishing() && !air && (tab == 0 || sessions.active());
    networkChecks.monitor(needed, networkWatcher != null);
  }

  private void refreshNetwork() {
    if (!started || isFinishing() || air) return;
    Map<InetAddress, Long> current = addresses();
    if (networkScanIncomplete) {
      // addresses() scheduled a retry. Keep a live receiver on its original binding.
      return;
    }
    if (sessions.active()) {
      if (!binding.isCurrent(current)) stop("networkChanged");
    } else if (tab == 0 && homeViews != null && homeViews.lanCard != null && lan.changed(current)) {
      homeViews.lanCard.update(current);
    }
  }

  @Override
  protected void onStart() {
    super.onStart();
    started = true;
    watchNetwork();
  }

  private void watchNetwork() {
    ConnectivityManager cm = getSystemService(ConnectivityManager.class);
    NetworkRequest request =
        new NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build();
    networkWatcher =
        new ConnectivityManager.NetworkCallback() {
          @Override
          public void onLinkPropertiesChanged(Network network, LinkProperties properties) {
            if (this == networkWatcher) networkChecks.changed();
          }

          @Override
          public void onLost(Network network) {
            if (this != networkWatcher) return;
            if (sessions.active() && binding.network == network.getNetworkHandle())
              stop("networkChanged");
            networkChecks.changed();
          }
        };
    try {
      cm.registerNetworkCallback(request, networkWatcher, handler);
    } catch (RuntimeException unavailable) {
      networkWatcher = null;
    }
    updateNetworkChecks();
    networkChecks.changed();
  }

  private void unwatchNetwork() {
    networkChecks.monitor(false, false);
    if (networkWatcher == null) return;
    try {
      getSystemService(ConnectivityManager.class).unregisterNetworkCallback(networkWatcher);
    } catch (IllegalArgumentException alreadyRemoved) {
    }
    networkWatcher = null;
  }

  private String key, state = "idle", detail = "";
  private int tab, seq, vw = 16, vh = 9;
  private int pipAspect;
  private boolean playing, muted, ko, ready, air, crop, installed;
  private static final String AIR_PACKAGE = "io.github.jqssun.airplay";
  private static final String AIR_RELEASES =
      "https://github.com/jqssun/android-airplay-server/releases/latest";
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
    Glass.card(v, false);
    pad(v, Glass.PAD, Glass.PAD);
    return v;
  }

  private void gap(LinearLayout parent, int n) {
    View space = new View(this);
    parent.addView(space, lp(dp(n), dp(n)));
  }

  private TextView text(CharSequence s, int sp, int color, boolean bold) {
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
    TextView v = text(label, 15, primary ? BG : INK, true);
    v.setGravity(Gravity.CENTER);
    v.setMinHeight(dp(48));
    pad(v, 16, 8);
    v.setBackground(
        new RippleDrawable(
            android.content.res.ColorStateList.valueOf(0x406887ff),
            Glass.control(this, primary),
            null));
    buttonRole(v);
    v.setOnClickListener(listener);
    return v;
  }

  private void buttonRole(TextView v) {
    v.setAccessibilityDelegate(
        new View.AccessibilityDelegate() {
          @Override
          public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
            super.onInitializeAccessibilityNodeInfo(host, info);
            info.setClassName(Button.class.getName());
          }
        });
    v.setFocusable(true);
  }

  private void textAction(TextView v, int outlineColor) {
    buttonRole(v);
    v.setGravity(Gravity.CENTER_VERTICAL);
    v.setMinHeight(dp(48));
    GradientDrawable outline = shape(Color.TRANSPARENT, Glass.INNER, 0);
    outline.setStroke(dp(2), outlineColor);
    StateListDrawable focus = new StateListDrawable();
    focus.addState(new int[] {android.R.attr.state_focused}, outline);
    v.setBackground(focus);
    pad(v, 8, 4);
  }

  private void fill(LinearLayout row, View item) {
    row.addView(item, new LinearLayout.LayoutParams(0, -2, 1));
  }

  private void line(LinearLayout v, String label, String message) {
    line(v, label, text(message, 14, SOFT, false));
  }

  private void line(LinearLayout v, String label, View description) {
    if (v.getChildCount() > 0) gap(v, 24);
    TextView title = text(label, 16, INK, true);
    v.addView(title);
    if (tab == 1) {
      boolean initial = guideExpanded.getOrDefault(label, v.getChildCount() == 1);
      description.setVisibility(initial ? View.VISIBLE : View.GONE);
      textAction(title, ACCENT);
      title.setCompoundDrawablePadding(dp(8));
      title.setCompoundDrawablesWithIntrinsicBounds(
          0, 0, initial ? R.drawable.collapse : R.drawable.expand, 0);
      title.setContentDescription(
          label + t(initial ? ", 접기" : ", 펼치기", initial ? ", collapse" : ", expand"));
      title.setOnClickListener(
          view -> {
            boolean show = description.getVisibility() != View.VISIBLE;
            guideExpanded.put(label, show);
            description.setVisibility(show ? View.VISIBLE : View.GONE);
            title.setCompoundDrawablesWithIntrinsicBounds(
                0, 0, show ? R.drawable.collapse : R.drawable.expand, 0);
            title.setContentDescription(
                label + t(show ? ", 접기" : ", 펼치기", show ? ", collapse" : ", expand"));
          });
    }
    description.setPadding(0, dp(8), 0, 0);
    v.addView(description);
  }

  private void step(LinearLayout card, int number, String title, String detail) {
    gap(card, 24);
    LinearLayout row = box(true);
    row.setGravity(Gravity.TOP);
    TextView count = text(Integer.toString(number), 14, ACCENT, true);
    count.setGravity(Gravity.CENTER);
    count.setBackground(shape(0xffeaf1ff, 12, 0));
    row.addView(count, lp(dp(32), dp(32)));
    gap(row, 16);
    LinearLayout copy = box(false);
    copy.addView(text(title, 16, INK, true));
    gap(copy, 8);
    copy.addView(text(detail, 14, SOFT, false));
    fill(row, copy);
    card.addView(row);
  }

  private void feature(LinearLayout panel, String title, String detail) {
    panel.addView(new MirrorArt(this), lp(-1, dp(112)));
    gap(panel, 16);
    panel.addView(text(title, 24, Color.WHITE, true));
    gap(panel, 8);
    panel.addView(text(detail, 15, LIGHT, false));
    gap(panel, 24);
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
    air = prefs.getBoolean("air", true);
    crop = prefs.getBoolean("crop", false);
    installed = airIntent() != null;
    muted = prefs.getBoolean("muted", false);
    ko = Locale.getDefault().getLanguage().equals("ko");
    root = new FrameLayout(this);
    root.setBackgroundColor(Color.BLACK);
    stage = new FrameLayout(this);
    root.addView(stage);
    surface = new SurfaceView(this);
    surface.getHolder().addCallback(this);
    stage.addView(surface, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    stage.setContentDescription(t("재생 조작 버튼 표시", "Show playback controls"));
    stage.setOnClickListener(
        v -> {
          if (playing) showControls();
        });
    stage.setFocusable(false);
    screen = new FrameLayout(this);
    screen.setFocusable(false);
    screen.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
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

  private Map<InetAddress, Long> addresses() {
    Map<InetAddress, Long> networks = new LinkedHashMap<>();
    networkScanIncomplete = false;
    ConnectivityManager cm;
    Network[] candidates;
    try {
      cm = getSystemService(ConnectivityManager.class);
      candidates = cm.getAllNetworks();
    } catch (RuntimeException unavailable) {
      networkScanIncomplete = true;
      networkChecks.retry();
      return networks;
    }
    for (Network n : candidates) {
      try {
        NetworkCapabilities caps = cm.getNetworkCapabilities(n);
        if (caps == null
            || (!caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
                && !caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) continue;
        LinkProperties links = cm.getLinkProperties(n);
        if (links != null)
          for (LinkAddress a : links.getLinkAddresses()) {
            InetAddress ip = a.getAddress();
            if (ip instanceof Inet4Address && ip.isSiteLocalAddress())
              networks.merge(ip, n.getNetworkHandle(), Math::min);
          }
      } catch (RuntimeException unavailable) {
        // A disappearing interface must not hide a healthy connection later in the list.
        networkScanIncomplete = true;
        networkChecks.retry();
      }
    }
    return networks;
  }

  private String serverUrl() {
    return "rtmp://" + binding.address.getHostAddress() + ":1935/live";
  }

  private String url() {
    return serverUrl() + "/" + key;
  }

  // Keep the original selectable text, including leading zeroes, and speak the key digit by digit.
  private CharSequence withStreamKey(String prefix, boolean grouped) {
    String digits = grouped ? key.substring(0, 4) + " " + key.substring(4) : key;
    SpannableString value = new SpannableString(prefix + digits);
    value.setSpan(
        new TtsSpan.DigitsBuilder(key).build(),
        prefix.length(),
        value.length(),
        Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
    return value;
  }

  private boolean listening() {
    return sessions.active() && !state.equals("starting");
  }

  private View connectionFields() {
    if (state.equals("starting")) return text(status(), 14, SOFT, false);
    if (!sessions.active())
      return text(
          t("수신을 시작하면 서버 주소와 키가 여기에 표시됩니다.", "Start the receiver to see both fields."),
          14,
          SOFT,
          false);
    LinearLayout fields = box(false);
    TextView values = text(withStreamKey(serverUrl() + "\n", false), 14, SOFT, false);
    values.setTextIsSelectable(true);
    fields.addView(values);
    gap(fields, 16);
    LinearLayout row = box(true);
    fill(
        row,
        button(
            t("서버 주소 복사", "Copy server URL"),
            false,
            v -> {
              if (listening()) copy(serverUrl());
            }));
    gap(row, 8);
    fill(
        row,
        button(
            t("키 복사", "Copy key"),
            false,
            v -> {
              if (listening()) copy(key);
            }));
    fields.addView(row);
    return fields;
  }

  private void start() {
    if (!started || air || tab != 0 || sessions.active() || isFinishing() || isDestroyed()) return;
    if (!ready) {
      toast(t("잠시 후 다시 시도하세요", "Try again shortly"));
      return;
    }
    Map<InetAddress, Long> ips = addresses();
    if (networkScanIncomplete) {
      networkChecks.retry();
      toast(t("네트워크를 확인하는 중입니다.", "Checking network. Try again shortly."));
      return;
    }
    binding = lan.forStart(ips);
    if (binding == null) {
      // Never bind a replacement address on a tap meant for the previous network.
      homeViews.lanCard.update(ips);
      if (!ips.isEmpty()) toast(t("네트워크가 변경되었습니다. 주소를 확인하세요.", "Network changed. Check the address."));
      return;
    }
    key = String.format(Locale.US, "%08d", random.nextInt(100000000));
    int id = ++seq;
    state = "starting";
    tab = 0;
    detail = "";
    Receiver receiver =
        new Receiver(
            binding.address,
            key,
            surface.getHolder().getSurface(),
            muted,
            new Player.Events() {
              public void status(String s) {
                handler.post(
                    () -> {
                      if (id != seq) return;
                      state = s;
                      if (playing && !s.equals("playing") && isInPictureInPictureMode()) {
                        finish();
                        stop("idle");
                        return;
                      }
                      if (s.equals("playing")) {
                        playing = true;
                        playerScreen();
                        return;
                      }
                      if (s.equals("listenerLost")) {
                        stop("networkChanged");
                        return;
                      }
                      if (s.equals("bind")) {
                        stop(binding.isCurrent(addresses()) ? "bind" : "networkChanged");
                        return;
                      }
                      if (playing) {
                        playing = false;
                        tab = 0;
                        detail = "";
                        home();
                      } else if (s.equals("ready")) {
                        home();
                      } else if (receiverStatus != null) {
                        // A sender retry must not detach the focused button or reset the scroll view.
                        String label = MainActivity.this.status();
                        if (!label.contentEquals(receiverStatus.getText()))
                          receiverStatus.setText(label);
                      }
                    });
              }

              public void size(int w, int h) {
                handler.post(
                    () -> {
                      if (id == seq) {
                        vw = w;
                        vh = h;
                        if (playing && isInPictureInPictureMode()) updateMiniPlayer();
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
    sessions.start(receiver);
    networkChecks.changed();
    getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    home();
  }

  private void stop(String reason) {
    dismissHomeDialog();
    seq++;
    if (isInPictureInPictureMode() && !isFinishing()) finish();
    sessions.stop();
    binding = null;
    playing = false;
    key = null;
    detail = "";
    state = reason;
    handler.removeCallbacks(hide);
    getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
    if (!isFinishing()) home();
  }

  private void fit() {
    int w = stage.getWidth(), h = stage.getHeight();
    if (w < 1 || h < 1) return;
    VideoLayout size = new VideoLayout(w, h, vw, vh, crop && !isInPictureInPictureMode());
    surface.setLayoutParams(new FrameLayout.LayoutParams(size.width, size.height, Gravity.CENTER));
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
      case "networkChanged":
        return t("네트워크 변경 · 수신을 다시 시작하세요", "Network changed · restart receiver");
      case "noVideo":
        return t("송신 앱에서 영상을 켜세요", "Enable video on the sender");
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

  private Intent airIntent() {
    return getPackageManager().getLaunchIntentForPackage(AIR_PACKAGE);
  }

  @Override
  protected void onResume() {
    super.onResume();
    boolean available = airIntent() != null;
    if (available != installed) {
      installed = available;
      if (air) home();
    }
  }

  private void openAir() {
    Intent intent = airIntent();
    if (intent == null) {
      intent = new Intent(Intent.ACTION_VIEW, Uri.parse(AIR_RELEASES));
    }
    try {
      startActivity(intent);
    } catch (ActivityNotFoundException | SecurityException e) {
      toast(t("앱이나 브라우저를 열 수 없습니다.", "Cannot open the app or browser."));
    }
  }

  private void mode(boolean useAir) {
    if (sessions.active()) return;
    air = useAir;
    prefs.edit().putBoolean("air", air).apply();
    home();
  }

  // This is a snapshot of the tablet's default route, not an AirPlay discovery probe.
  private String airNetworkHint() {
    try {
      ConnectivityManager cm = getSystemService(ConnectivityManager.class);
      Network active = cm == null ? null : cm.getActiveNetwork();
      NetworkCapabilities caps = active == null ? null : cm.getNetworkCapabilities(active);
      if (caps != null) {
        // A VPN may also report the underlying Wi-Fi transport.
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
          return t("VPN 사용 중 · 로컬 네트워크 접근이 허용되는지 확인하세요.",
              "VPN active. Check that it allows local network access.");
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
          return t("기본 연결은 유선 LAN입니다. 아이폰과 같은 공유기인지 확인하세요.",
              "Ethernet is the default. Check that the iPhone uses the same router.");
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI))
          return t("기본 연결은 Wi-Fi입니다. 아이폰에서도 같은 Wi-Fi를 선택하세요.",
              "Wi-Fi is the default. Select the same Wi-Fi on your iPhone.");
        if (caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR))
          return t("기본 연결은 모바일 데이터입니다. Wi-Fi 연결을 확인하세요.",
              "Mobile data is the default. Check your Wi-Fi connection.");
      }
    } catch (RuntimeException unavailable) {
      // Network access can change while reading the default route.
    }
    return t("기본 연결을 확인할 수 없습니다. Wi-Fi 설정을 확인하세요.",
        "Default network unknown. Check Wi-Fi settings.");
  }

  private void checkAirPlay() {
    if (!air || !canShowHomeDialog()) return;
    String receiver =
        airIntent() == null
            ? t("수신 앱을 열 수 없습니다. 태블릿에 설치되어 있는지 확인하세요.",
                "Receiver unavailable. Check its installation on the tablet.")
            : t("수신 앱을 열 수 있습니다. 앱에서 수신을 켜고 표시된 이름을 확인하세요.",
                "Receiver available. Open it, start reception and check its name.");
    showHomeDialog(
        new AlertDialog.Builder(this)
            .setTitle(t("AirPlay 연결 점검", "AirPlay connection check"))
            .setMessage(
                receiver + "\n\n" + airNetworkHint() + "\n\n"
                    + t("아이폰의 화면 미러링 목록에 이름이 없으면 게스트 Wi-Fi나 기기 간 통신 차단 여부를 확인하세요.",
                        "If the name is missing from Screen Mirroring on iPhone, check for guest Wi-Fi or client isolation."))
            .setNeutralButton(
                t("Wi-Fi 설정", "Wi-Fi settings"),
                (dialog, which) -> {
                  try {
                    startActivity(new Intent(android.provider.Settings.ACTION_WIFI_SETTINGS));
                  } catch (ActivityNotFoundException | SecurityException unavailable) {
                    toast(t("설정에서 Wi-Fi를 직접 확인하세요.", "Check Wi-Fi in Settings."));
                  }
                }));
  }

  private void airCards(LinearLayout left, LinearLayout right) {
    feature(
        left,
        t("아이폰 화면 미러링", "Mirror your iPhone"),
        installed
            ? t(
                "태블릿에서 수신 앱을 열고 아이폰 제어센터에서 연결하세요.",
                "Open the tablet receiver, then connect from Control Center.")
            : t(
                "태블릿에 AirPlay Receiver를 설치하세요.\n아이폰에는 앱이 필요 없어요.",
                "Install AirPlay Receiver on this tablet. No app is needed on your iPhone."));
    left.addView(
        button(
            installed
                ? t("수신 앱 열기", "Open receiver")
                : t("GitHub에서 수신 앱 받기", "Get receiver on GitHub"),
            true,
            v -> openAir()));
    gap(left, 8);
    left.addView(button(t("연결 점검", "Check connection"), false, v -> checkAirPlay()));
    right.addView(text(t("연결 순서", "How to connect"), 20, INK, true));
    step(
        right,
        1,
        t("태블릿 준비", "Prepare the tablet"),
        t(
            "두 기기를 같은 Wi-Fi에 연결하고 수신 앱을 켜세요.",
            "Join the same Wi-Fi on both devices and start the receiver."));
    step(
        right,
        2,
        t("화면 미러링 선택", "Select Screen Mirroring"),
        t(
            "아이폰 제어센터에서 ‘화면 미러링’을 누르세요.\n수신 앱에 표시된 이름을 선택하세요.",
            "In iPhone Control Center, tap Screen Mirroring and choose the receiver name."));
    step(
        right,
        3,
        t("미러링 중단", "Stop mirroring"),
        t(
            "아이폰에서 미러링을 중단한 뒤 태블릿의 수신 앱도 꺼 주세요.",
            "Stop mirroring on your iPhone, then turn off the receiver on the tablet."));
  }

  private TextView streamKeyLabel() {
    TextView digits = text(withStreamKey("", true), 32, Color.WHITE, true);
    digits.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
    digits.setTextDirection(View.TEXT_DIRECTION_LTR);
    digits.setBreakStrategy(android.text.Layout.BREAK_STRATEGY_SIMPLE);
    // Measure once at the requested font size so widening a pane always restores it.
    float preferred = digits.getTextSize();
    Paint paint = digits.getPaint();
    String value = digits.getText().toString();
    float line = paint.measureText(value);
    float group = Math.max(paint.measureText(value, 0, 4), paint.measureText(value, 5, 9));
    digits.addOnLayoutChangeListener(
        (v, l, t, r, b, ol, ot, or, ob) -> {
          if (r - l == or - ol) return;
          int width = r - l - digits.getTotalPaddingLeft() - digits.getTotalPaddingRight();
          float size = HomeLayout.keyTextSize(width - dp(2), preferred, line, group);
          digits.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, size);
        });
    return digits;
  }

  // Keep the card attached when Wi-Fi or Ethernet changes, including during keyboard navigation.
  private final class LanCard {
    final TextView address = text("", 14, LIGHT, true);
    final TextView action;
    boolean available;

    LanCard(LinearLayout left) {
      address.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
      address.setMinHeight(dp(48));
      address.setGravity(Gravity.CENTER_VERTICAL);
      pad(address, 8, 4);
      left.addView(address);
      gap(left, 16);
      action =
          button(
              "",
              true,
              v -> {
                if (!v.isAttachedToWindow()) return;
                if (available) start();
                else {
                  update(addresses());
                  if (!available && !networkScanIncomplete)
                    toast(t("사용 가능한 LAN 주소가 없습니다.", "No LAN address available."));
                }
              });
      left.addView(action);
      update(addresses());
    }

    void update(Map<InetAddress, Long> current) {
      InetAddress selected = lan.display(current, networkScanIncomplete);
      boolean multiple = !networkScanIncomplete && lan.hasAlternatives();
      available = selected != null;
      String label =
          available
              ? "LAN    " + selected.getHostAddress()
              : t("사용 가능한 LAN 주소 없음", "No LAN address available");
      if (networkScanIncomplete)
        label = (available ? label + "   ·   " : "") + t("네트워크 확인 중", "Checking network");
      else if (multiple) label += t("   ·   주소 변경", "   ·   Change address");
      if (!label.contentEquals(address.getText())) address.setText(label);
      String buttonLabel =
          available ? t("수신 시작", "Start receiver") : t("다시 확인", "Check again");
      if (!buttonLabel.contentEquals(action.getText())) action.setText(buttonLabel);
      if (multiple == address.isClickable()) return;
      if (multiple) {
        textAction(address, LIGHT);
        address.setOnClickListener(
            v -> {
              if (!v.isAttachedToWindow()) return;
              Map<InetAddress, Long> latest = addresses();
              // A partial scan can still match the displayed list. Keep selection and label in sync.
              if (networkScanIncomplete) return;
              lan.next(latest);
              update(latest);
            });
      } else {
        if (address.hasFocus()) action.requestFocus();
        address.setOnClickListener(null);
        address.setClickable(false);
        address.setFocusable(false);
        address.setAccessibilityDelegate(null);
      }
    }
  }

  private void rtmpCards(LinearLayout left, LinearLayout right) {
    if (!sessions.active()) {
      feature(
          left,
          state.equals("idle") ? t("RTMP 화면 수신", "Receive an RTMP stream") : status(),
          t(
              "아이폰과 태블릿을 같은 네트워크에 연결하세요.",
              "Connect both devices to the same network. Use a screen sender on your iPhone."));
      homeViews.lanCard = new LanCard(left);
    } else if (state.equals("starting")) {
      left.addView(text(status(), 22, Color.WHITE, true));
      gap(left, 24);
      left.addView(button(t("취소", "Cancel"), false, v -> stop("idle")));
    } else {
      receiverStatus = text(status(), 22, Color.WHITE, true);
      receiverStatus.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
      left.addView(receiverStatus);
      gap(left, 24);
      left.addView(text(t("스트림 키", "Stream key"), 14, LIGHT, true));
      gap(left, 8);
      left.addView(streamKeyLabel());
      gap(left, 8);
      TextView u = text(withStreamKey(serverUrl() + "/", false), 14, LIGHT, false);
      u.setTextIsSelectable(true);
      left.addView(u);
      gap(left, 24);
      LinearLayout actions = box(true);
      fill(
          actions,
          button(
              t("주소 복사", "Copy URL"),
              true,
              v -> {
                if (listening()) copy(url());
              }));
      gap(actions, 8);
      fill(actions, button(t("QR 보기", "Show QR"), false, v -> qr()));
      left.addView(actions);
      gap(left, 8);
      left.addView(button(t("수신 종료", "Stop receiver"), false, v -> stop("idle")));
    }
    right.addView(text(t("아이폰에서 보내기", "Send from iPhone"), 20, INK, true));
    step(
        right,
        1,
        t("송신 앱 열기", "Open a sender"),
        t(
            "Larix Screencaster 같은 RTMP 앱에서 새 연결을 만드세요.",
            "Create a connection in an RTMP app such as Larix Screencaster."));
    step(
        right,
        2,
        t("주소 입력", "Enter the URL"),
        t(
            "키를 포함한 전체 주소를 입력하세요.\n영상은 H.264, 소리는 AAC로 설정하세요.",
            "Include all eight key digits. Select H.264 video and AAC audio."));
    step(
        right,
        3,
        t("방송 시작", "Start broadcasting"),
        t(
            "아이폰에서 화면 방송을 승인하면 재생이 시작됩니다.",
            "Approve the screen broadcast on your iPhone to begin playback."));
    gap(right, 24);
    right.addView(
        text(
            t(
                "RTMP는 암호화되지 않습니다. 신뢰하는 Wi-Fi에서만 사용하세요.",
                "RTMP is unencrypted. Use trusted Wi-Fi only."),
            13,
            SOFT,
            false));
  }

  private HomeViews homeViews;

  private final class HomeViews extends HomeLayout {
    final LinearLayout body = new CappedLinearLayout(MainActivity.this, 960);
    final LinearLayout bar = box(true), content = box(false);
    LinearLayout columns, left, right;
    LanCard lanCard;

    @Override
    void apply(boolean wide, boolean shortWindow) {
      pad(body, wide ? 16 : 8, shortWindow ? 8 : 16);
      pad(bar, shortWindow ? 0 : 8, 0);
      // Let the header scroll in shallow panes. Keep the scroll view and its buttons attached.
      LinearLayout parent = shortWindow ? content : body;
      if (bar.getParent() != parent) {
        if (bar.getParent() != null) ((ViewGroup) bar.getParent()).removeView(bar);
        LinearLayout.LayoutParams params = lp(-1, -2);
        params.bottomMargin = dp(8);
        parent.addView(bar, 0, params);
      }
      if (columns != null) {
        columns.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        left.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -2, 1) : lp(-1, -2));
        right.setLayoutParams(wide ? new LinearLayout.LayoutParams(0, -2, 1) : lp(-1, -2));
      }
    }
  }

  private void addHeading(LinearLayout bar) {
    String heading = tab == 0 ? "PadCast" : tab == 1 ? t("사용법", "Guide") : t("설정", "Settings");
    TextView title = text(heading, 24, INK, true);
    title.setAccessibilityHeading(true);
    if (tab != 1 && !sessions.active()) {
      fill(bar, title);
      return;
    }

    TextView badge =
        text(air ? "AirPlay" : listening() ? t("수신 중", "RTMP on") : "RTMP", 13, ACCENT, true);
    pad(badge, 16, 8);
    badge.setBackground(shape(0xffdee8fa, 16, 0));

    // Use the actual space left after the logo and insets, at the user's text size.
    title.measure(0, 0);
    badge.measure(0, 0);
    int rowWidth = title.getMeasuredWidth() + dp(8) + badge.getMeasuredWidth();
    LinearLayout.LayoutParams titleParams = new LinearLayout.LayoutParams(0, -2, 1);
    LinearLayout labels =
        new LinearLayout(this) {
          @Override
          protected void onMeasure(int widthSpec, int heightSpec) {
            boolean stack = MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED
                && MeasureSpec.getSize(widthSpec) < rowWidth;
            setOrientation(stack ? VERTICAL : HORIZONTAL);
            titleParams.width = stack ? LayoutParams.MATCH_PARENT : 0;
            titleParams.weight = stack ? 0 : 1;
            titleParams.bottomMargin = stack ? dp(4) : 0;
            super.onMeasure(widthSpec, heightSpec);
          }
        };
    labels.setGravity(Gravity.CENTER_VERTICAL);
    labels.setBaselineAligned(false);
    labels.addView(title, titleParams);
    labels.addView(badge, lp(-2, -2));
    fill(bar, labels);
  }

  private void home() {
    if (playing) return;
    updateNetworkChecks();
    handler.removeCallbacks(hide);
    controls = null;
    stats = mute = null;
    stage.setClickable(false);
    stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
    if (Build.VERSION.SDK_INT >= 30 && getWindow().getInsetsController() != null)
      getWindow().getInsetsController().show(WindowInsets.Type.systemBars());
    else
      getWindow()
          .getDecorView()
          .setSystemUiVisibility(
              View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
    receiverStatus = null;
    screen.removeAllViews();
    screen.setVisibility(View.VISIBLE);
    screen.setClickable(true);
    root.setBackgroundColor(0xfff1f5fb);
    screen.setBackgroundColor(0xfff1f5fb);
    homeViews = new HomeViews();
    LinearLayout body = homeViews.body, bar = homeViews.bar, content = homeViews.content;
    body.setOrientation(LinearLayout.VERTICAL);
    screen.addView(body, new FrameLayout.LayoutParams(-1, -1, Gravity.CENTER));
    bar.setBaselineAligned(false);
    bar.addView(logo(40));
    gap(bar, 16);
    addHeading(bar);
    ScrollView scroll = new ScrollView(this);
    scroll.setVerticalScrollBarEnabled(false);
    body.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
    content.setClipChildren(false);
    pad(content, 8, 8);
    content.setClipToPadding(false);
    scroll.setClipChildren(false);
    scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
    if (tab == 0) {
      if (!sessions.active()) {
        if (connectionModes == null)
          connectionModes =
              new GlassTabs(
                  this, new String[] {"AirPlay", "RTMP"}, air ? 0 : 1, false, i -> mode(i == 0));
        connectionModes.attach(content, air ? 0 : 1);
        gap(content, 24);
      }
      LinearLayout layout = homeViews.columns = box(false);
      layout.setGravity(Gravity.TOP);
      layout.setClipChildren(false);
      content.addView(layout);
      LinearLayout left = homeViews.left = card();
      LinearLayout right = homeViews.right = card();
      Glass.card(left, true);
      layout.addView(left);
      gap(layout, 24);
      layout.addView(right);
      if (air) airCards(left, right);
      else rtmpCards(left, right);
    } else if (tab == 1 && air) {
      LinearLayout guide = card();
      content.addView(guide);
      line(
          guide,
          t("목록에 이름이 없을 때", "Receiver missing?"),
          t(
              "PadCast 대신 수신 앱이 표시하는 이름을 찾으세요. 두 기기가 같은 공유기에 연결되어 있는지 확인하고 게스트 Wi-Fi는 피하세요.",
              "Look for the name in the receiver app. Use the same router and avoid isolated guest"
                  + " Wi-Fi."));
      line(
          guide,
          t("재생 설정", "Playback controls"),
          t(
              "AirPlay의 음량과 화면 설정은 수신 앱에서 변경하세요. PadCast 재생 설정은 RTMP에만 적용됩니다.",
              "Use the receiver app for AirPlay controls. PadCast playback settings apply only to"
                  + " RTMP."));
      line(
          guide,
          t("다른 연결 방법", "Another option"),
          t(
              "태블릿에 앱을 추가하고 싶지 않다면 수신 탭에서 RTMP를 선택하세요. 아이폰에 송신 앱이 필요합니다.",
              "To use only PadCast on the tablet, choose RTMP in Cast. This requires an iPhone"
                  + " sender app."));
    } else if (tab == 1) {
      LinearLayout c = card();
      content.addView(c);
      line(c, t("주소와 키를 따로 입력할 때", "Separate server and key fields"), connectionFields());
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
          t("재생 조작과 종료", "Controls and disconnecting"),
          t(
              "영상을 탭하거나 Tab 키로 버튼을 표시하세요. 방향키로 이동하고 Enter로 선택하세요. Esc는 버튼만 숨깁니다.\n"
                  + "수신을 종료하거나 다른 앱으로 이동하면 주소와 키가 만료됩니다. 작은 창에서는 수신이 유지됩니다.",
              "Tap the video or press Tab to show controls. Use arrow keys to move and Enter to select."
                  + " Esc hides the controls.\nStopping reception or leaving PadCast expires the address"
                  + " and key. Picture-in-picture keeps the session active."));
    } else {
      LinearLayout c = card();
      content.addView(c);
      line(
          c,
          t("RTMP 재생 설정", "RTMP playback"),
          t(
              "화면 채우기는 가장자리를 자릅니다. 수신 중에는 화면이 켜져 있습니다.",
              "Fill crops the edges. The screen stays on during reception."));
      gap(c, 16);
      Switch sw = new Switch(this);
      sw.setText(t("소리 끄기", "Mute audio"));
      sw.setTextColor(INK);
      sw.setChecked(muted);
      sw.setMinHeight(dp(56));
      sw.setOnCheckedChangeListener((v, on) -> setMute(on));
      Glass.toggle(sw);
      c.addView(sw);
      gap(c, 8);
      Switch zoom = new Switch(this);
      zoom.setText(t("화면 채우기", "Fill screen"));
      zoom.setTextColor(INK);
      zoom.setChecked(crop);
      zoom.setMinHeight(dp(56));
      zoom.setOnCheckedChangeListener((v, on) -> setCrop(on));
      Glass.toggle(zoom);
      c.addView(zoom);
      gap(content, 24);
      c = card();
      content.addView(c);
      line(
          c,
          t("빠른 실행", "Quick access"),
          t("빠른 설정의 편집 메뉴에서 PadCast 타일을 추가하세요.", "Edit Quick Settings and add the PadCast tile."));
      if (Build.VERSION.SDK_INT >= 33) {
        gap(c, 16);
        c.addView(button(t("빠른 설정에 추가", "Add to Quick Settings"), false, v -> requestTile()));
      }
      gap(content, 24);
      c = card();
      content.addView(c);
      line(
          c,
          t("내 기기에서만", "Local playback"),
          t(
              "PadCast는 방송을 저장하거나 외부 서버로 전달하지 않습니다. 키가 노출되면 수신을 껐다가 다시 시작하세요.",
              "PadCast does not record or relay the stream. Restart the receiver to change the"
                  + " key."));
      gap(c, 24);
      c.addView(text("PadCast   0.2.0    /    WaraGe", 15, ACCENT, true));
      gap(c, 8);
      c.addView(text("QR  ·  ZXing Core 3.5.3  ·  Apache 2.0", 13, SOFT, false));
      gap(c, 8);
      c.addView(button(t("오픈소스 라이선스", "Open source license"), false, v -> license()));
    }
    Configuration config = getResources().getConfiguration();
    homeViews.resize(config.screenWidthDp, config.screenHeightDp);
    gap(body, 8);
    if (navigation == null) {
      String[] labels =
          ko ? new String[] {"수신", "사용법", "설정"} : new String[] {"Cast", "Guide", "Settings"};
      navigation =
          new GlassTabs(
              this,
              labels,
              tab,
              true,
              index -> {
                tab = index;
                home();
              });
    }
    navigation.attach(body, tab);
    ((LinearLayout.LayoutParams) navigation.getLayoutParams()).setMargins(dp(8), 0, dp(8), 0);
  }

  private AlertDialog homeDialog;

  private boolean canShowHomeDialog() {
    return started
        && !playing
        && !isFinishing()
        && !isDestroyed()
        && (homeDialog == null || !homeDialog.isShowing());
  }

  private void dismissHomeDialog() {
    AlertDialog dialog = homeDialog;
    homeDialog = null;
    if (dialog != null) dialog.dismiss();
  }

  private void showHomeDialog(AlertDialog.Builder builder) {
    AlertDialog dialog = builder.setPositiveButton(android.R.string.ok, null).create();
    dialog.setOnDismissListener(
        closed -> {
          // A previous dialog's callback can arrive after its replacement has opened.
          if (homeDialog == closed) homeDialog = null;
        });
    Window window = dialog.getWindow();
    if (window != null)
      window.setBackgroundDrawable(new InsetDrawable(Glass.panel(this, Glass.OUTER), dp(16)));
    dialog.show();
    homeDialog = dialog;
  }

  private void license() {
    if (!canShowHomeDialog()) return;
    try (java.io.InputStream in = getAssets().open("ZXING-LICENSE.txt");
        Scanner s = new Scanner(in, "UTF-8")) {
      showHomeDialog(
          new AlertDialog.Builder(this).setTitle("ZXing").setMessage(s.useDelimiter("\\A").next()));
    } catch (Exception e) {
      toast("Apache License 2.0");
    }
  }

  private void qr() {
    if (!listening() || !canShowHomeDialog()) return;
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
      iv.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
      // Keep the entire code in view in split screen. The selectable URL can scroll below it.
      ScrollView scroll =
          new ScrollView(this) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
              int cap = dp(290);
              if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED)
                cap = Math.min(cap, MeasureSpec.getSize(heightSpec));
              if (iv.getMaxHeight() != cap) iv.setMaxHeight(cap);
              super.onMeasure(widthSpec, heightSpec);
            }
          };
      LinearLayout content = box(false);
      pad(content, 16, 0);
      content.addView(iv, lp(-1, -2));
      TextView address = text(withStreamKey(serverUrl() + "/", false), 15, INK, false);
      address.setTextIsSelectable(true);
      pad(address, 0, 8);
      content.addView(address);
      scroll.addView(content, new ScrollView.LayoutParams(-1, -2));
      showHomeDialog(
          new AlertDialog.Builder(this)
              .setTitle(t("RTMP 주소 · 텍스트 QR", "RTMP URL · text QR"))
              .setView(scroll));
    } catch (Exception e) {
      toast(t("주소를 직접 입력하세요", "Enter the address manually"));
    }
  }

  private void requestTile() {
    if (Build.VERSION.SDK_INT < 33) return;
    try {
      getSystemService(StatusBarManager.class)
          .requestAddTileService(
              new ComponentName(this, CastTile.class),
              "PadCast",
              Icon.createWithResource(this, R.drawable.ic_tile),
              getMainExecutor(),
              result -> {
                if (isDestroyed()) return;
                if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED)
                  toast(t("이미 추가된 타일입니다.", "Tile already added."));
                else if (result == StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED)
                  toast(t("빠른 설정에 추가했습니다.", "Added to Quick Settings."));
                else if (result != StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_NOT_ADDED)
                  toast(t("빠른 설정에서 직접 추가하세요.", "Add the tile manually in Quick Settings."));
              });
    } catch (RuntimeException unavailable) {
      toast(t("빠른 설정에서 직접 추가하세요.", "Add the tile manually in Quick Settings."));
    }
  }

  private void setMute(boolean value) {
    muted = value;
    prefs.edit().putBoolean("muted", value).apply();
    sessions.mute(value);
  }

  private void setCrop(boolean on) {
    crop = on;
    prefs.edit().putBoolean("crop", on).apply();
    fit();
  }

  private PictureInPictureParams miniParams(int aspect) {
    return new PictureInPictureParams.Builder()
        .setAspectRatio(new android.util.Rational(aspect, 1000))
        .build();
  }

  private void updateMiniPlayer() {
    int aspect = VideoLayout.pipAspect(vw, vh);
    if (aspect == pipAspect) return;
    try {
      setPictureInPictureParams(miniParams(aspect));
      pipAspect = aspect;
    } catch (IllegalStateException | IllegalArgumentException | SecurityException ignored) {
      // The system may reject a resize during a transition. Still fit the video in the current window.
    }
  }

  private void miniPlayer() {
    int aspect = VideoLayout.pipAspect(vw, vh);
    try {
      if (enterPictureInPictureMode(miniParams(aspect))) {
        pipAspect = aspect;
        return;
      }
    } catch (IllegalStateException | IllegalArgumentException | SecurityException ignored) {
    }
    toast(t("작은 창을 사용할 수 없습니다.", "Picture-in-picture unavailable."));
  }

  @Override
  public void onPictureInPictureModeChanged(boolean mini, Configuration cfg) {
    super.onPictureInPictureModeChanged(mini, cfg);
    if (!playing) return;
    if (mini) {
      handler.removeCallbacks(hide);
      stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
      controls.setVisibility(View.GONE);
      updateMiniPlayer();
      fit();
    } else playerScreen();
  }

  private void showControls() {
    if (isInPictureInPictureMode()) return;
    controls.setVisibility(View.VISIBLE);
    handler.removeCallbacks(hide);
    AccessibilityManager accessibility = getSystemService(AccessibilityManager.class);
    if (accessibility.isTouchExplorationEnabled()) return;
    int timeout = 6000;
    if (Build.VERSION.SDK_INT >= 29)
      timeout =
          accessibility.getRecommendedTimeoutMillis(
              timeout,
              AccessibilityManager.FLAG_CONTENT_CONTROLS | AccessibilityManager.FLAG_CONTENT_TEXT);
    handler.postDelayed(hide, timeout);
  }

  @Override
  public boolean dispatchKeyEvent(KeyEvent event) {
    int key = event.getKeyCode();
    boolean down = event.getAction() == KeyEvent.ACTION_DOWN;
    // Consume the rest of a reveal gesture so the same press cannot activate a button.
    if (key != KeyEvent.KEYCODE_UNKNOWN && key == consumedControlKey) {
      if (!down) consumedControlKey = KeyEvent.KEYCODE_UNKNOWN;
      if (!down || event.getRepeatCount() > 0) return true;
      consumedControlKey = KeyEvent.KEYCODE_UNKNOWN;
    }
    if (!playing
        || controls == null
        || isInPictureInPictureMode()
        || !down
        || event.isCtrlPressed()
        || event.isAltPressed()
        || event.isMetaPressed())
      return super.dispatchKeyEvent(event);
    switch (key) {
      case KeyEvent.KEYCODE_ESCAPE:
        handler.removeCallbacks(hide);
        hide.run();
        consumedControlKey = key;
        return true;
      case KeyEvent.KEYCODE_TAB:
      case KeyEvent.KEYCODE_DPAD_UP:
      case KeyEvent.KEYCODE_DPAD_DOWN:
      case KeyEvent.KEYCODE_DPAD_LEFT:
      case KeyEvent.KEYCODE_DPAD_RIGHT:
      case KeyEvent.KEYCODE_DPAD_CENTER:
      case KeyEvent.KEYCODE_ENTER:
      case KeyEvent.KEYCODE_NUMPAD_ENTER:
        boolean reveal = controls.getVisibility() != View.VISIBLE || !controls.hasFocus();
        showControls();
        if (reveal) {
          mute.requestFocusFromTouch();
          consumedControlKey = key;
          return true;
        }
        break;
    }
    return super.dispatchKeyEvent(event);
  }

  private void playerScreen() {
    dismissHomeDialog();
    if (isInPictureInPictureMode()) {
      fit();
      return;
    }
    receiverStatus = null;
    homeViews = null;
    screen.removeAllViews();
    stage.setClickable(true);
    stage.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_YES);
    root.setBackgroundColor(Color.BLACK);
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
    // Measure against the actual inset window, including narrow split-screen panes.
    ScrollView panel =
        new ScrollView(this) {
          @Override
          protected void onMeasure(int widthSpec, int heightSpec) {
            int width = Math.min(dp(440), MeasureSpec.getSize(widthSpec));
            super.onMeasure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), heightSpec);
          }
        };
    panel.setBackground(Glass.panel(this, Glass.OUTER));
    panel.setClipToOutline(true);
    panel.setFocusable(false);
    panel.setOnScrollChangeListener(
        (v, x, y, oldX, oldY) -> {
          if (playing && controls == v && v.isShown()) showControls();
        });
    LinearLayout overlay = box(false);
    pad(overlay, 16, 16);
    stats = text(detail.isEmpty() ? "LIVE   ·   PadCast" : detail, 13, ACCENT, true);
    stats.setGravity(Gravity.CENTER);
    overlay.addView(stats);
    gap(overlay, 8);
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
    gap(bar, 8);
    fill(bar, button(t("종료", "Stop"), true, v -> stop("idle")));
    overlay.addView(bar);
    gap(overlay, 8);
    LinearLayout tools = box(true);
    fill(
        tools,
        button(
            crop ? t("맞추기", "Fit") : t("채우기", "Fill"),
            false,
            v -> {
              setCrop(!crop);
              ((TextView) v).setText(crop ? t("맞추기", "Fit") : t("채우기", "Fill"));
              showControls();
            }));
    if (getPackageManager()
        .hasSystemFeature(android.content.pm.PackageManager.FEATURE_PICTURE_IN_PICTURE)) {
      gap(tools, 8);
      fill(tools, button(t("작은 창", "PiP"), false, v -> miniPlayer()));
    }
    overlay.addView(tools);
    panel.addView(overlay, new ScrollView.LayoutParams(-1, -2));
    FrameLayout.LayoutParams p =
        new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER_HORIZONTAL | Gravity.BOTTOM);
    p.setMargins(dp(16), dp(8), dp(16), dp(16));
    screen.addView(panel, p);
    controls = panel;
    showControls();
    fit();
  }

  @Override
  public void onBackPressed() {
    if (!playing && tab != 0) {
      tab = 0;
      home();
    } else if (sessions.active()) stop("idle");
    else super.onBackPressed();
  }

  @Override
  public void onConfigurationChanged(Configuration c) {
    super.onConfigurationChanged(c);
    // The playback panel remeasures itself. Recreating it would reveal hidden controls
    // and drop keyboard focus on every split-screen resize.
    if (playing) fit();
    else if (homeViews != null) homeViews.resize(c.screenWidthDp, c.screenHeightDp);
  }

  @Override
  protected void onStop() {
    started = false;
    unwatchNetwork();
    dismissHomeDialog();
    if (sessions.active()) stop("idle");
    super.onStop();
  }

  @Override
  protected void onDestroy() {
    seq++;
    sessions.close();
    handler.removeCallbacksAndMessages(null);
    super.onDestroy();
  }

  public void surfaceCreated(SurfaceHolder h) {
    ready = true;
  }

  public void surfaceChanged(SurfaceHolder h, int f, int w, int height) {}

  public void surfaceDestroyed(SurfaceHolder h) {
    ready = false;
    if (sessions.active()) stop("idle");
  }
}
