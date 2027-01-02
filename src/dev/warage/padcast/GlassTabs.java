package dev.warage.padcast;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.*;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.animation.OvershootInterpolator;
import android.widget.*;
import java.util.function.IntConsumer;

/** A single sliding lens behind individually focusable menu items. */
final class GlassTabs extends CappedLinearLayout {
  private final float d;
  private final IntConsumer action;
  private final TabGesture gesture;
  private final TextView[] items;
  private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
  private final RectF lens = new RectF();
  private Shader fill, rim;
  private int selected, pointer = -1;
  private float position, grab;
  private ValueAnimator motion, wave;
  private float progress = 1;
  private final Path clip = new Path();
  private final Paint reflection = new Paint(Paint.ANTI_ALIAS_FLAG);

  GlassTabs(Context context, String[] labels, int initial, boolean icons, IntConsumer action) {
    super(context, icons ? 440 : 420);
    this.action = action;
    d = getResources().getDisplayMetrics().density;
    gesture = new TabGesture(ViewConfiguration.get(context).getScaledTouchSlop());
    items = new TextView[labels.length];
    setOrientation(HORIZONTAL);
    setGravity(Gravity.CENTER_VERTICAL);
    setLayoutDirection(LAYOUT_DIRECTION_LTR);
    setBaselineAligned(false);
    setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_YES);
    setBackground(Glass.panel(context, 60));
    setWillNotDraw(false);
    setElevation(dp(6));
    setOutlineAmbientShadowColor(0xff91a5c4);
    setOutlineSpotShadowColor(0xff91a5c4);
    int inset = dp(8);
    setPadding(inset, inset, inset, inset);
    int[] marks = {R.drawable.glass_cast, R.drawable.glass_guide, R.drawable.glass_settings};
    for (int i = 0; i < labels.length; i++) {
      int index = i;
      TextView item = new TextView(context);
      items[i] = item;
      item.setText(labels[i]);
      item.setGravity(Gravity.CENTER);
      item.setMinHeight(dp(icons ? 56 : 48));
      item.setPadding(dp(3), dp(4), dp(3), dp(4));
      item.setTextSize(icons ? 12 : 15);
      item.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
      item.setIncludeFontPadding(false);
      item.setFocusable(true);
      StateListDrawable focus = new StateListDrawable();
      GradientDrawable outline = new GradientDrawable();
      outline.setCornerRadius(dp(42));
      outline.setStroke(dp(3), 0xff214b91);
      focus.addState(new int[] {android.R.attr.state_focused}, outline);
      item.setBackground(focus);
      if (icons) {
        Drawable mark = context.getDrawable(marks[i]).mutate();
        mark.setBounds(0, 0, dp(23), dp(23));
        item.setCompoundDrawables(null, mark, null, null);
        item.setCompoundDrawablePadding(dp(3));
      }
      item.setAccessibilityDelegate(
          new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, AccessibilityNodeInfo info) {
              super.onInitializeAccessibilityNodeInfo(host, info);
              info.setClassName(Button.class.getName());
              info.setCollectionItemInfo(
                  AccessibilityNodeInfo.CollectionItemInfo.obtain(
                      0, 1, index, 1, false, host.isSelected()));
            }
          });
      item.setOnClickListener(v -> choose(index));
      addView(item, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1));
    }
    selected = initial;
    position = initial;
    colors();
  }

  @Override
  public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
    super.onInitializeAccessibilityNodeInfo(info);
    info.setCollectionInfo(
        AccessibilityNodeInfo.CollectionInfo.obtain(
            1, items.length, false, AccessibilityNodeInfo.CollectionInfo.SELECTION_MODE_SINGLE));
  }

  private int dp(float value) {
    return Math.round(d * value);
  }

  void attach(LinearLayout parent, int index) {
    if (getParent() != null) ((ViewGroup) getParent()).removeView(this);
    if (selected != index) {
      selected = index;
      colors();
      animateTo(index, 0);
    }
    LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
    params.gravity = Gravity.CENTER_HORIZONTAL;
    parent.addView(this, params);
  }

  private void colors() {
    for (int i = 0; i < items.length; i++) {
      TextView item = items[i];
      int tint = i == selected ? 0xff213e77 : 0xff566681;
      item.setTextColor(tint);
      item.setSelected(i == selected);
      Drawable icon = item.getCompoundDrawables()[1];
      if (icon != null) icon.setTint(tint);
    }
  }

  private void choose(int index) {
    boolean changed = index != selected;
    selected = index;
    colors();
    animateTo(index, 0);
    if (wave != null) wave.cancel();
    if (ValueAnimator.areAnimatorsEnabled()) {
      wave = ValueAnimator.ofFloat(0, 1);
      wave.setDuration(425);
      wave.addUpdateListener(
          a -> {
            progress = (float) a.getAnimatedValue();
            invalidate();
          });
      wave.start();
    } else progress = 1;
    if (changed) {
      // Switching pages detaches and reattaches this row. Preserve keyboard focus only.
      boolean restoreFocus = items[index].isFocused() && !isInTouchMode();
      action.accept(index);
      if (restoreFocus && isAttachedToWindow() && selected == index) items[index].requestFocus();
    }
  }

  private void update(float x, float pressure) {
    position = x;
    grab = pressure;
    for (int i = 0; i < items.length; i++) {
      float weight = Math.max(0, 1 - Math.abs(i - position));
      float s = 1 + weight * (.035f + .06f * grab);
      items[i].setScaleX(s);
      items[i].setScaleY(s);
      items[i].setTranslationY(-weight * grab * d * 1.5f);
    }
    invalidate();
  }

  private void animateTo(float x, float pressure) {
    if (motion != null) motion.cancel();
    if (!ValueAnimator.areAnimatorsEnabled()) {
      update(x, pressure);
      return;
    }
    float from = position, level = grab;
    motion = ValueAnimator.ofFloat(0, 1);
    motion.setDuration(pressure == 0 ? 310 : 130);
    motion.setInterpolator(new OvershootInterpolator(pressure == 0 ? 1.2f : .6f));
    motion.addUpdateListener(
        a -> {
          float t = (float) a.getAnimatedValue();
          update(from + (x - from) * t, level + (pressure - level) * t);
        });
    motion.start();
  }

  private float slot() {
    return (getWidth() - getPaddingLeft() - getPaddingRight()) / (float) items.length;
  }

  private float at(float x) {
    return Math.max(
        0, Math.min(items.length - 1, (x - getPaddingLeft()) / Math.max(1, slot()) - .5f));
  }

  @Override
  public boolean onInterceptTouchEvent(MotionEvent event) {
    return true;
  }

  @Override
  public boolean onTouchEvent(MotionEvent e) {
    int type = e.getActionMasked();
    if (type == MotionEvent.ACTION_DOWN) {
      pointer = e.getPointerId(0);
      int tab = Math.round(at(e.getX()));
      gesture.begin(e.getX(), e.getY(), tab);
      animateTo(tab, 1);
      return true;
    }
    int id = e.findPointerIndex(pointer);
    if (pointer == -1) return true;
    if (type == MotionEvent.ACTION_CANCEL
        || id < 0
        || (type == MotionEvent.ACTION_POINTER_UP && id == e.getActionIndex())) {
      pointer = -1;
      animateTo(selected, 0);
      return true;
    }
    float x = e.getX(id), y = e.getY(id);
    if (type == MotionEvent.ACTION_MOVE) {
      boolean wasDragging = gesture.dragging();
      if (!gesture.move(x, y)) {
        pointer = -1;
        animateTo(selected, 0);
        return true;
      }
      if (!wasDragging && gesture.dragging()) {
        getParent().requestDisallowInterceptTouchEvent(true);
        if (motion != null) motion.cancel();
      }
      if (gesture.dragging()) update(at(x), 1);
    } else if (type == MotionEvent.ACTION_UP) {
      pointer = -1;
      int target = gesture.release(x, y, getWidth(), getHeight(), Math.round(at(x)));
      if (target < 0) animateTo(selected, 0);
      else items[target].performClick();
    }
    return true;
  }

  @Override
  protected void onDetachedFromWindow() {
    if (pointer != -1) {
      pointer = -1;
      if (motion != null) motion.cancel();
      update(selected, 0);
    }
    super.onDetachedFromWindow();
  }

  @Override
  protected void onSizeChanged(int w, int h, int oldW, int oldH) {
    super.onSizeChanged(w, h, oldW, oldH);
    if (h < 1) return;
    fill =
        new LinearGradient(
            0,
            0,
            0,
            h,
            new int[] {0xffffffff, 0xffeff5ff, 0xffd4e4ff},
            null,
            Shader.TileMode.CLAMP);
    rim =
        new LinearGradient(
            0,
            0,
            0,
            h,
            new int[] {0xffffffff, 0x607692cb, 0x997992cb},
            null,
            Shader.TileMode.CLAMP);
  }

  @Override
  protected void onDraw(Canvas c) {
    super.onDraw(c);
    float w = slot(), center = getPaddingLeft() + (.5f + position) * w;
    float half = w * .5f + grab * 2 * d;
    float inset = getPaddingTop() - grab * 2 * d;
    lens.set(
        Math.max(d, center - half),
        inset,
        Math.min(getWidth() - d, center + half),
        getHeight() - inset);
    float r = lens.height() / 2;
    paint.setStyle(Paint.Style.FILL);
    paint.setShader(fill);
    c.drawRoundRect(lens, r, r, paint);
    if (progress < 1) {
      clip.rewind();
      clip.addRoundRect(lens, r, r, Path.Direction.CW);
      c.save();
      c.clipPath(clip);
      reflection.setColor(0xff7aadee);
      reflection.setAlpha((int) (62 * (1 - progress)));
      c.drawCircle(lens.centerX(), lens.centerY(), progress * w * .6f, reflection);
      c.restore();
    }
    paint.setStyle(Paint.Style.STROKE);
    paint.setStrokeWidth(d);
    paint.setShader(rim);
    c.drawRoundRect(lens, r, r, paint);
  }
}
