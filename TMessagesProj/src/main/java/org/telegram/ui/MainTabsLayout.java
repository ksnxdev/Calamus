package org.telegram.ui;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.AndroidUtilities.lerp;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.dynamicanimation.animation.DynamicAnimation;
import androidx.dynamicanimation.animation.FloatPropertyCompat;
import androidx.dynamicanimation.animation.SpringAnimation;
import androidx.dynamicanimation.animation.SpringForce;

import android.util.Log;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedLinearLayout;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.glass.GlassTabView;
import org.telegram.utils.glass.source.GlassSource;

import java.util.HashSet;
import java.util.Set;

import me.vkryl.android.animator.BoolAnimator;
import me.vkryl.android.animator.ListAnimator;
import me.vkryl.android.util.ClickHelper;

import uz.unnarsx.cherrygram.core.configs.CherrygramAppearanceConfig;

@SuppressLint("ViewConstructor")
public class MainTabsLayout extends AnimatedLinearLayout {

    private final Theme.ResourcesProvider resourcesProvider;

    public MainTabsLayout(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;
    }

    private static final float[] PASS_TEXT_SIZES_DP = {12f, 12f, 10f};
    private static final int[] PASS_PADDINGS_DP = {16, 8, 4};

    private int maxWidthPx;

    public void setMaxWidth(int maxWidthPx) {
        if (this.maxWidthPx != maxWidthPx) {
            this.maxWidthPx = maxWidthPx;
            requestLayout();
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        if (isForMainTabsCG) {
            onMeasureMainTabsCG(widthMeasureSpec, heightMeasureSpec);
            return;
        }
        int width = MeasureSpec.getSize(widthMeasureSpec);
        final int height = MeasureSpec.getSize(heightMeasureSpec);
        final int tabHeight = height - getPaddingTop() - getPaddingBottom();

        if (maxWidthPx > 0 && width > maxWidthPx) {
            width = maxWidthPx;
        }

        int screenWidth = getResources().getDisplayMetrics().widthPixels;
        int searchOffset = dp(DialogsActivity.MAIN_TABS_HEIGHT_WITH_MARGINS);
        int absoluteMaxLimit = screenWidth - searchOffset - dp(DialogsActivity.MAIN_TABS_MARGIN * 2);

        final boolean material = uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getMaterial3();
        final int maxTotalWidthForTabs = Math.max(0, (material ? width : Math.max(width, absoluteMaxLimit)) - getPaddingLeft() - getPaddingRight());
        final int minTotalWidthForTabs = material ? maxTotalWidthForTabs : Math.min(dp(320) / 2, maxTotalWidthForTabs);

        int chosenPass = PASS_TEXT_SIZES_DP.length - 1;
        float lastMeasuredTextSize = -1;
        for (int pass = 0; pass < PASS_TEXT_SIZES_DP.length; pass++) {
            if (PASS_TEXT_SIZES_DP[pass] != lastMeasuredTextSize) {
                measureTabTexts(PASS_TEXT_SIZES_DP[pass]);
                lastMeasuredTextSize = PASS_TEXT_SIZES_DP[pass];
            }
            final int padding = dp(PASS_PADDINGS_DP[pass]);
            float total = 0;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                if (!isViewVisible(getChildAt(a))) continue;
                final float withMargin = tabsTextWidth[a] + padding * 2;
                total += withMargin;
            }
            final boolean fits = total <= maxTotalWidthForTabs;
            if (fits || pass == PASS_TEXT_SIZES_DP.length - 1) {
                chosenPass = pass;
                break;
            }
        }

        if (material) chosenPass = 0;
        applyPassTextSize(chosenPass);

        final int tabPadding = dp(PASS_PADDINGS_DP[chosenPass]);
        final int maxTabTextWidthIfEq = (maxTotalWidthForTabs / Math.max(1, visibleChildCount)) - tabPadding * 2;

        float totalWidth = 0;
        int totalWeight = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = tabsTextWidthWithMargin[a] = 0;
                tabsWeight[a] = 0;
                continue;
            }

            tabsTextWidthWithMargin[a] = tabsTextWidth[a] + tabPadding * 2;
            tabsWeight[a] = tabsTextWidthWithMargin[a] > (maxTabTextWidthIfEq + tabPadding * 2) ? 0 : 1;

            totalWidth += tabsTextWidthWithMargin[a];
            totalWeight += tabsWeight[a];
        }

        if (totalWeight == 0) {
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsWeight[a] = isViewVisible(getChildAt(a)) ? 1 : 0;
            }
            totalWeight = visibleChildCount;
        }

        if (totalWidth > maxTotalWidthForTabs) {
            final float m = maxTotalWidthForTabs / totalWidth;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] *= m;
            }
        } else if (totalWidth < minTotalWidthForTabs) {
            final float growW = minTotalWidthForTabs - totalWidth;
            final float growP = growW / totalWeight;

            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] += growP * tabsWeight[a];
            }
        }

        int l = 0;
        int visibleIndex = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            if (!isViewVisible(getChildAt(a))) {
                continue;
            }

            tabsWidth[a] = material ? Math.round((++visibleIndex) * (float) maxTotalWidthForTabs / Math.max(1, visibleChildCount)) - l : Math.round(tabsTextWidthWithMargin[a]);
            tabsLeftPos[a] = l;
            l += tabsWidth[a];
        }
        setMeasuredDimension(material && MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY ? width : l + getPaddingLeft() + getPaddingRight(), height);
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            child.measure(
                MeasureSpec.makeMeasureSpec(tabsWidth[a], MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tabHeight, MeasureSpec.EXACTLY));
        }

        calculateTotalSizesAfterMeasure();
    }

    public interface Tab {
        float measureTextWidth();
        default float measureTextWidth(float textSizeDp) { return measureTextWidth(); }
        default void setTextSizeDp(float textSizeDp) {}
    }



    // fills tabsTextWidth[] and return visible child count;

    private float[] tabsTextWidth;
    private float[] tabsTextWidthWithMargin;
    private int[] tabsWeight;
    private int[] tabsWidth;

    private int[] tabsLeftPos;


    private int visibleChildCount;
    private int biggestTabTextWidth;

    private void measureTabTexts(float textSizeDp) {
        final int childCount = getChildCount();
        if (tabsTextWidth == null || tabsTextWidth.length < childCount) {
            tabsTextWidth = new float[childCount];
            tabsTextWidthWithMargin = new float[childCount];
            tabsWeight = new int[childCount];
            tabsLeftPos = new int[childCount];
            tabsWidth = new int[childCount];
        }

        float maxTabWidthF = 0;
        int index = 0;

        for (int a = 0; a < childCount; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = -1;
                continue;
            }

            final float tabWidth;
            if (child instanceof MainTabsLayout.Tab) {
                tabWidth = ((MainTabsLayout.Tab) child).measureTextWidth(textSizeDp);
            } else {
                tabWidth = 0;
            }

            tabsTextWidth[a] = tabWidth;
            maxTabWidthF = Math.max(maxTabWidthF, tabWidth);
            index++;
        }

        biggestTabTextWidth = (int) Math.ceil(maxTabWidthF);
        visibleChildCount = index;
    }

    private void applyPassTextSize(int pass) {
        final float textSizeDp = PASS_TEXT_SIZES_DP[pass];
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof MainTabsLayout.Tab) {
                ((MainTabsLayout.Tab) child).setTextSizeDp(textSizeDp);
            }
        }
    }

    @Override
    protected void setChildVisibilityFactor(View view, float factor) {
        final float s = lerp(0.7f, 1f, factor);
        view.setAlpha(factor);
        view.setScaleX(s);
        view.setScaleY(s);
    }

    @Override
    protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        checkVisualWidth();
    }

    @Override
    protected void onItemsChanged() {
        super.onItemsChanged();
        checkVisualWidth();
    }

    private void checkVisualWidth() {
        for (int a = 0, N = getEntriesCount(); a < N; a++) {
            final ListAnimator.Entry<Holder> entry = getEntry(a);
            final float width = entry.getRectF().width();
            ((GlassTabView) entry.item.view).setVisualWidth(width);
        }
    }








    private org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable liquidSelector;
    private GlassSource liquidBackdropSource;
    private final uz.ksnxdev.calamus.CalamusGlass.NavigationLens liquidLens = new uz.ksnxdev.calamus.CalamusGlass.NavigationLens();
    private final RectF liquidBounds = new RectF();
    private View liquidTab;
    private float liquidCenter;
    private float liquidTarget;
    private boolean liquidPageDrag;
    private boolean liquidTouchCandidate;
    private boolean liquidDirectDrag;
    private boolean liquidTouchCaptured;
    private float liquidTouchX;
    private float liquidTouchY;
    private float liquidGrabOffset;
    private long liquidDownTime;
    private View liquidDownTab;
    private float liquidLift;
    private final SpringAnimation liquidMotion = new SpringAnimation(this,
            new FloatPropertyCompat<MainTabsLayout>("liquidCenter") {
                @Override public float getValue(MainTabsLayout view) { return view.liquidCenter; }
                @Override public void setValue(MainTabsLayout view, float value) {
                    view.liquidCenter = value;
                    view.invalidate();
                }
            }).setSpring(new SpringForce().setStiffness(480f).setDampingRatio(0.76f));
    private final SpringAnimation liquidLiftMotion = new SpringAnimation(this,
            new FloatPropertyCompat<MainTabsLayout>("liquidLift") {
                @Override public float getValue(MainTabsLayout view) { return view.liquidLift; }
                @Override public void setValue(MainTabsLayout view, float value) {
                    view.liquidLift = value;
                    view.invalidate();
                }
            }).setSpring(new SpringForce().setStiffness(440f).setDampingRatio(0.72f))
            .setMinimumVisibleChange(0.002f);

    public void setLiquidSelector(org.telegram.ui.Components.blur3.drawable.BlurredBackgroundDrawable selector, GlassSource backdropSource) {
        liquidSelector = selector;
        liquidBackdropSource = backdropSource;
        liquidSelector.setCallback(this);
        for (int i = 0; i < getChildCount(); i++) {
            if (getChildAt(i) instanceof GlassTabView tab) tab.setSkipDrawSelector(true);
        }
        liquidCenter = 0;
        invalidate();
    }

    public void setLiquidGesturePosition(float position, boolean active) {
        if (liquidSelector == null) return;
        liquidPageDrag = active && !liquidTouchCaptured && !drawCustomSelector && getChildCount() > 0;
        if (liquidPageDrag) {
            float bounded = Math.max(0, Math.min(getChildCount() - 1, position));
            View from = getChildAt((int) bounded);
            View to = getChildAt((int) Math.ceil(bounded));
            float start = from.getX() + from.getWidth() / 2f;
            float end = to.getX() + to.getWidth() / 2f;
            liquidMotion.cancel();
            liquidTarget = liquidCenter = lerp(start, end, bounded - (int) bounded);
        }
        invalidate();
    }

    @Override
    protected boolean verifyDrawable(android.graphics.drawable.Drawable drawable) {
        return drawable == liquidSelector || super.verifyDrawable(drawable);
    }

    public void setTabSelected(View tab, boolean animated) {
        if (uz.ksnxdev.calamus.CalamusGlass.isSelected()) {
            liquidTab = tab;
            if (!animated) {
                liquidMotion.cancel();
                liquidCenter = 0;
            }
            invalidate();
        }
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child instanceof GlassTabView) {
                ((GlassTabView) child).setSelected(child == tab, animated);
                if (liquidSelector != null) ((GlassTabView) child).setSkipDrawSelector(true);
            }
        }
    }

    private View findSelectedTab() {
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }

            if (child instanceof GlassTabView) {
                if (((GlassTabView) child).isTabSelected()) {
                    return child;
                }
            }
        }
        return null;
    }

    private final Runnable restoreDrawSelector = () -> setSkipDrawSelector(false);

    private boolean drawCustomSelector;
    private void setSkipDrawSelector(boolean skipDrawSelector) {
        drawCustomSelector = skipDrawSelector;
        if (drawCustomSelector) {
            selectorPaint.setColor(Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), 0.16f));
        }
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (child.getVisibility() != View.VISIBLE) {
                continue;
            }

            if (child instanceof GlassTabView) {
                ((GlassTabView) child).setSkipDrawSelector(skipDrawSelector || liquidSelector != null);
            }
        }
        invalidate();
    }







    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        if (liquidSelector != null && uz.ksnxdev.calamus.CalamusGlass.isSelected()) {
            if (updateLiquidBounds()) {
                float lift = Math.max(0f, Math.min(1.05f, liquidLift));
                if (lift > 0.015f && liquidLens.draw(canvas, getWidth(), getHeight(), liquidBounds, lift,
                        Theme.multAlpha(Theme.getColor(Theme.key_glass_tabSelected, resourcesProvider), 0.13f),
                        this::drawLiquidBackdrop, this::drawLiquidChildren)) return;
                liquidSelector.setRadius(liquidBounds.height() / 2f);
                liquidSelector.setBounds(Math.round(liquidBounds.left), Math.round(liquidBounds.top),
                        Math.round(liquidBounds.right), Math.round(liquidBounds.bottom));
                liquidSelector.draw(canvas);
            }
        } else if (drawCustomSelector) {
            final float x = animatedLongSelectedViewCenterX + animatedLongSelectedViewOffsetX;
            final float sWidth = uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getMaterial3() ? Math.min(dp(64), getInterpolatedWidthByX(x, this)) : getInterpolatedWidthByX(x, this);
            final float sHeight = uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getMaterial3() ? dp(32) : getHeight() - getPaddingTop() - getPaddingBottom();

            canvas.drawRoundRect(
                    x - sWidth / 2f, uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getMaterial3() ? getPaddingTop() : (getHeight() - sHeight) / 2f,
                    x + sWidth / 2f, uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getMaterial3() ? getPaddingTop() + sHeight : (getHeight() + sHeight) / 2f,
                    sHeight / 2f, sHeight / 2f, selectorPaint);
        }

        super.dispatchDraw(canvas);
    }


    private void drawLiquidChildren(Canvas canvas) {
        super.dispatchDraw(canvas);
    }

    private void drawLiquidBackdrop(Canvas canvas) {
        canvas.drawColor(Theme.getColor(Theme.key_windowBackgroundWhite, resourcesProvider));
        if (liquidBackdropSource != null) {
            float x = liquidSelector.getSourceOffsetX(), y = liquidSelector.getSourceOffsetY();
            int saved = canvas.save();
            canvas.translate(-x, -y);
            liquidBackdropSource.draw(canvas, x, y + Math.min(0f, liquidBounds.top), x + getWidth(), y + getHeight());
            canvas.restoreToCount(saved);
        }
        if (getBackground() != null) getBackground().draw(canvas);
    }

    private boolean updateLiquidBounds() {
        View selected = liquidTab != null ? liquidTab : findSelectedTab();
        if (selected == null || selected.getWidth() <= 0) return false;
        float center = selected.getX() + selected.getWidth() / 2f;
        if (liquidCenter == 0) {
            liquidCenter = center;
            liquidTarget = center;
        } else if (!drawCustomSelector && !liquidPageDrag && !liquidTouchCaptured && Math.abs(center - liquidTarget) > 0.5f) {
            liquidTarget = center;
            if (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled()) {
                liquidMotion.animateToFinalPosition(center);
            } else {
                liquidMotion.cancel();
                liquidCenter = center;
            }
        }
        float x = drawCustomSelector ? animatedLongSelectedViewCenterX + animatedLongSelectedViewOffsetX : liquidCenter;
        if (drawCustomSelector) {
            liquidMotion.cancel();
            liquidCenter = x;
            liquidTarget = x;
        }
        float lift = Math.max(0f, Math.min(1.08f, liquidLift));
        float bubbleScale = uz.ksnxdev.calamus.CalamusConfig.INSTANCE.getGlassBubbleScale() / 100f;
        float idleHeight = Math.max(dp(1), getHeight() - getPaddingTop() - getPaddingBottom());
        float panelHeight = Math.max(idleHeight, getHeight() - 2 * dp(DialogsActivity.MAIN_TABS_MARGIN - 0.334f));
        float heldHeight = panelHeight * bubbleScale;
        float height = idleHeight + (heldHeight - idleHeight) * Math.min(1f, lift);
        float width = Math.max(dp(20), getInterpolatedWidthByX(x, this) - dp(4));
        float lag = liquidTarget - x;
        float stretch = Math.min(dp(22), Math.abs(lag) * 0.28f) * lift;
        float widthScale = 1f + (bubbleScale - 0.95f) * lift;
        float halfWidth = Math.max(width * widthScale, height) / 2f;
        float leftWidth = halfWidth + stretch * (lag > 0 ? 1f : .2f);
        float rightWidth = halfWidth + stretch * (lag < 0 ? 1f : .2f);
        float available = Math.max(1f, getWidth() - dp(4));
        float scale = Math.min(1f, available / (leftWidth + rightWidth));
        leftWidth *= scale;
        rightWidth *= scale;
        x = Math.max(dp(2) + leftWidth, Math.min(getWidth() - dp(2) - rightWidth, x));
        float y = Math.min(getHeight() / 2f, getHeight() - dp(2) - height / 2f);
        liquidBounds.set(x - leftWidth, y - height / 2f, x + rightWidth, y + height / 2f);
        return true;
    }

    final Paint selectorPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    final SpringAnimation scaleX = new SpringAnimation(this, DynamicAnimation.SCALE_X, 1f);
    final SpringAnimation scaleY = new SpringAnimation(this, DynamicAnimation.SCALE_Y, 1f);

    final SpringAnimation selectedTabPositionOffsetX = new SpringAnimation(this, new FloatPropertyCompat<MainTabsLayout>("selectedTabPositionOffsetX") {
        @Override
        public float getValue(MainTabsLayout object) {
            return object.animatedLongSelectedViewOffsetX;
        }

        @Override
        public void setValue(MainTabsLayout object, float value) {
            object.animatedLongSelectedViewOffsetX = value;
            object.invalidate();
        }
    });
    final SpringAnimation selectedTabPositionX = new SpringAnimation(this, new FloatPropertyCompat<MainTabsLayout>("selectedTabPositionX") {
        @Override
        public float getValue(MainTabsLayout object) {
            return object.animatedLongSelectedViewCenterX;
        }

        @Override
        public void setValue(MainTabsLayout object, float value) {
            object.animatedLongSelectedViewCenterX = value;
            object.invalidate();
        }
    });

    {
        selectedTabPositionOffsetX.setSpring(new SpringForce(1)
            .setStiffness(SpringForce.STIFFNESS_MEDIUM)
            .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY));
        scaleX.setSpring(new SpringForce(1f)
            .setStiffness(250)
            .setDampingRatio(0.25f));
        scaleY.setSpring(new SpringForce(1f)
            .setStiffness(250)
            .setDampingRatio(0.25f));
        selectedTabPositionX.setSpring(new SpringForce(1f)
            .setStiffness(SpringForce.STIFFNESS_MEDIUM)
            .setDampingRatio(SpringForce.DAMPING_RATIO_LOW_BOUNCY));
    }

    private float animatedLongSelectedViewCenterX;
    private float animatedLongSelectedViewOffsetX;

    private boolean isInLongPress;
    private float lastLongSelectedViewCenterX;
    private float lastLongSelectedViewWidth;
    private View lastLongSelectedView;




    public static View findChildUnder(ViewGroup parent, float x, float y) {
        for (int i = parent.getChildCount() - 1; i >= 0; i--) {
            View child = parent.getChildAt(i);

            if (child.getVisibility() != View.VISIBLE) continue;

            if (x >= child.getLeft() && x <= child.getRight()
                    && y >= child.getTop() && y <= child.getBottom()) {
                return child;
            }
        }
        return null;
    }

    private void checkLongMove(float x_, float y, boolean start, boolean end) {
        final float x = clampXToChildrenCenters(x_, this);
        final View found = findNearestVisibleChildByX(x, this);
        if (start) {
            View selected = findSelectedTab();
            if (selected != null) {
                animatedLongSelectedViewCenterX = selected.getX() + selected.getWidth() / 2f;
                animatedLongSelectedViewOffsetX = animatedLongSelectedViewCenterX - x;
                selectedTabPositionOffsetX.animateToFinalPosition(0);
                if (selected != found && found != null) {
                    found.performClick();
                }
            }
            selectedTabPositionX.cancel();
        }

        if (!end) {
            animatedLongSelectedViewCenterX = x;
            invalidate();
        }

        if (found != null) {
            lastLongSelectedView = found;
            setTabSelected(found, true);

            if (end) {
                final float vw = found.getWidth();
                final float cx = found.getX() + vw / 2f;
                if (lastLongSelectedViewWidth != vw || lastLongSelectedViewCenterX != cx) {
                    selectedTabPositionX.animateToFinalPosition(cx);
                }
            }
        }
    }

    private final Set<View> tabsWithIgnoreClick = new HashSet<>();
    public void addTabToIgnoreClick(View v) {
        tabsWithIgnoreClick.add(v);
    }

    private final BoolAnimator animatorIsScaled = new BoolAnimator(0, (a, factor, c, g) -> {
        setScaleX(lerp(1, 1.019f, factor));
        setScaleY(lerp(1, 1.019f, factor));
    }, CubicBezierInterpolator.EASE_OUT_QUINT, 380);

    private final ClickHelper clickHelper = new ClickHelper(new ClickHelper.Delegate() {
        @Override
        public boolean needClickAt(View view, float x, float y) {
            lastLongSelectedView = null;
            final View found = findChildUnder(MainTabsLayout.this, x, y);
            return found != null && !tabsWithIgnoreClick.contains(found);
        }

        @Override
        public void onClickAt(View view, float x, float y) {
        }

        @Override
        public boolean needLongPress(float x, float y) {
            return true;
        }

        @Override
        public boolean needCancelTouchBySlopMove() {
            return false;
        }


        @Override
        public boolean onLongPressRequestedAt(View view, float x, float y) {
            checkPivot(view, x, y);
            isInLongPress = true;
            AndroidUtilities.cancelRunOnUIThread(restoreDrawSelector);
            setSkipDrawSelector(true);
            checkLongMove(x, y, true, false);
            invalidate();
            longTouchStart();
            return true;
        }

        @Override
        public void onLongPressMove(View view, MotionEvent e, float x, float y, float startX, float startY) {
            checkPivot(view, x, y);
            checkLongMove(x, y, false, false);
            invalidate();
        }

        @Override
        public long getLongPressDuration() {
            return ClickHelper.Delegate.super.getLongPressDuration() * 750 / 1000;
        }

        @Override
        public void onLongPressFinish(View view, float x, float y) {
            checkPivot(view, x, y);
            checkLongMove(x, y, false, true);
            isInLongPress = false;
            AndroidUtilities.runOnUIThread(restoreDrawSelector, 450);
            if (lastLongSelectedView != null) {
                lastLongSelectedView.performClick();
            }
            lastLongSelectedView = null;
            invalidate();
            longTouchEnd();
        }

        @Override
        public void onLongPressCancelled(View view, float x, float y) {
            checkPivot(view, x, y);
            checkLongMove(x, y, false, true);
            isInLongPress = false;
            AndroidUtilities.runOnUIThread(restoreDrawSelector, 450);
            lastLongSelectedView = null;
            invalidate();
            longTouchEnd();
        }

        private void longTouchStart() {
            animatorIsScaled.setValue(true, true);

            /*
            if (!scaleX.isRunning()) {
                scaleX.setStartVelocity(-0.45f);
                scaleY.setStartVelocity(-0.45f);
            }
            scaleX.animateToFinalPosition(1.012f);
            scaleY.animateToFinalPosition(1.012f);
            */
        }

        private void longTouchEnd() {
            animatorIsScaled.setValue(false, true);

            /*
            if (!scaleX.isRunning()) {
                scaleX.setStartVelocity(0.25f);
                scaleY.setStartVelocity(0.25f);
            }
            scaleX.animateToFinalPosition(1f);
            scaleY.animateToFinalPosition(1f);
            */
        }
    });

    @Override
    public void setScaleY(float scaleY) {
        super.setScaleY(scaleY);
        checkLayerType();
    }

    @Override
    public void setScaleX(float scaleX) {
        super.setScaleX(scaleX);
        checkLayerType();
    }

    private void checkLayerType() {
        final int layerType = Math.abs(getScaleX() - 1f) < 0.0001f && Math.abs(getScaleY() - 1f) < 0.0001f ?
            View.LAYER_TYPE_NONE : View.LAYER_TYPE_HARDWARE;

        if (getLayerType() != layerType) {
            setLayerType(layerType, null);
            invalidate();
        }
    }


    private void checkPivot(View view, float x, float y) {
        float w = view.getWidth();
        float h = view.getHeight();

        if (w <= 0f || h <= 0f) {
            return;
        }

        float cx = w * 0.5f;
        float cy = h * 0.5f;

        float dx = x - cx;
        float dy = y - cy;

        float halfW = w * 0.5f;
        float halfH = h * 0.5f;

        float nx = dx / halfW;
        float ny = dy / halfH;

        float r = (float) Math.sqrt(nx * nx + ny * ny);

        float pivotX;
        float pivotY;

        if (r > 1e-4f) {
            float mappedR = 1.5f * r / (r + 0.5f);

            float scale = mappedR / r;
            pivotX = cx + dx * scale;
            pivotY = cy + dy * scale;
        } else {
            pivotX = cx;
            pivotY = cy;
        }

        pivotX = lerp(cx, pivotX, 1f);
        pivotY = lerp(cy, pivotY, 3f);

        view.setPivotX(pivotX);
        view.setPivotY(pivotY);
    }

    @Override
    public boolean dispatchTouchEvent(MotionEvent ev) {
        if (liquidSelector != null && uz.ksnxdev.calamus.CalamusGlass.isSelected() && handleLiquidDrag(ev)) return true;
        clickHelper.onTouchEvent(this, ev);
        return super.dispatchTouchEvent(ev);
    }

    private boolean handleLiquidDrag(MotionEvent event) {
        int action = event.getActionMasked();
        float x = event.getX();
        float y = event.getY();
        if (action == MotionEvent.ACTION_DOWN) {
            liquidDownTab = findChildUnder(this, x, y);
            liquidTouchCandidate = liquidDownTab != null;
            liquidTouchX = x;
            liquidTouchY = y;
            liquidDownTime = event.getEventTime();
            liquidDirectDrag = false;
            View selected = liquidTab != null ? liquidTab : findSelectedTab();
            if (liquidDownTab != null && liquidDownTab == selected) {
                liquidGrabOffset = x - selected.getX() - selected.getWidth() / 2f;
                beginLiquidTouch();
                return true;
            }
        } else if (action == MotionEvent.ACTION_MOVE && liquidTouchCandidate && !isInLongPress) {
            float dx = Math.abs(x - liquidTouchX);
            float dy = Math.abs(y - liquidTouchY);
            if (!liquidDirectDrag && dx > android.view.ViewConfiguration.get(getContext()).getScaledTouchSlop() && dx > dy) {
                if (!liquidTouchCaptured) {
                    MotionEvent cancel = MotionEvent.obtain(event);
                    cancel.setAction(MotionEvent.ACTION_CANCEL);
                    clickHelper.onTouchEvent(this, cancel);
                    super.dispatchTouchEvent(cancel);
                    cancel.recycle();
                    liquidGrabOffset = 0;
                    beginLiquidTouch();
                }
                liquidDirectDrag = true;
            }
            if (liquidDirectDrag) {
                float target = clampXToChildrenCenters(x - liquidGrabOffset, this);
                float overscroll = x - liquidGrabOffset - target;
                target += Math.max(-dp(8), Math.min(dp(8), overscroll * 0.18f));
                if (Math.abs(target - liquidTarget) > 0.1f) {
                    liquidTarget = target;
                    liquidMotion.animateToFinalPosition(target);
                }
                return true;
            }
            if (liquidTouchCaptured) return true;
        } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
            liquidTouchCandidate = false;
            if (liquidTouchCaptured) {
                boolean dragged = liquidDirectDrag;
                liquidDirectDrag = false;
                liquidTouchCaptured = false;
                requestDisallowInterceptTouchEvent(false);
                liquidLiftMotion.animateToFinalPosition(0f);
                if (action == MotionEvent.ACTION_UP) {
                    if (dragged) {
                        View target = findNearestVisibleChildByX(clampXToChildrenCenters(x - liquidGrabOffset, this), this);
                        if (target != null && target != liquidTab) target.performClick();
                    } else if (liquidDownTab != null) {
                        if (event.getEventTime() - liquidDownTime >= android.view.ViewConfiguration.getLongPressTimeout()
                                && liquidDownTab.isLongClickable()) {
                            liquidDownTab.performLongClick();
                        } else {
                            liquidDownTab.performClick();
                        }
                    }
                }
                liquidDownTab = null;
                invalidate();
                return true;
            }
            liquidDownTab = null;
        }
        return liquidTouchCaptured;
    }

    private void beginLiquidTouch() {
        liquidTouchCaptured = true;
        liquidPageDrag = false;
        liquidMotion.cancel();
        requestDisallowInterceptTouchEvent(true);
        View selected = liquidTab != null ? liquidTab : findSelectedTab();
        if (selected != null && liquidCenter == 0) {
            liquidCenter = selected.getX() + selected.getWidth() / 2f;
        }
        liquidTarget = liquidCenter;
        if (selected != null && selected == liquidDownTab) {
            liquidTarget = selected.getX() + selected.getWidth() / 2f;
            liquidMotion.animateToFinalPosition(liquidTarget);
        }
        liquidLiftMotion.animateToFinalPosition(1f);
    }

    @Override
    protected void onDetachedFromWindow() {
        liquidMotion.cancel();
        liquidLiftMotion.cancel();
        liquidTouchCaptured = liquidTouchCandidate = liquidDirectDrag = false;
        liquidDownTab = null;
        liquidLift = 0;
        liquidCenter = 0;
        super.onDetachedFromWindow();
    }


    private static float clampXToChildrenCenters(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return x;
        }

        float min = Float.MAX_VALUE;
        float max = -Float.MAX_VALUE;
        boolean found = false;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;

            if (centerX < min) min = centerX;
            if (centerX > max) max = centerX;

            found = true;
        }

        if (!found) {
            return x;
        }

        if (x < min) return min;
        if (x > max) return max;
        return x;
    }

    @Nullable
    private static View findNearestVisibleChildByX(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return null;
        }

        View nearest = null;
        float nearestDistance = Float.MAX_VALUE;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;
            float distance = Math.abs(centerX - x);

            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = view;
            }
        }

        return nearest;
    }

    private static float getInterpolatedWidthByX(float x, ViewGroup parent) {
        if (parent == null || parent.getChildCount() == 0) {
            return 0f;
        }

        View left = null;
        View right = null;

        for (int i = 0; i < parent.getChildCount(); i++) {
            View view = parent.getChildAt(i);
            if (view == null || view.getVisibility() != View.VISIBLE) {
                continue;
            }

            float centerX = view.getX() + view.getWidth() * 0.5f;

            if (centerX <= x && (left == null || centerX > getCenterX(left))) {
                left = view;
            }

            if (centerX >= x && (right == null || centerX < getCenterX(right))) {
                right = view;
            }
        }

        if (left == null && right == null) {
            return 0f;
        }

        if (left == null) {
            return right.getWidth();
        }

        if (right == null) {
            return left.getWidth();
        }

        float leftX = getCenterX(left);
        float rightX = getCenterX(right);

        if (left == right || leftX == rightX) {
            return left.getWidth();
        }

        float ratio = (x - leftX) / (rightX - leftX);
        return lerp(left.getWidth(), right.getWidth(), ratio);
    }

    private static float getCenterX(View v) {
        return v.getX() + v.getWidth() * 0.5f;
    }

    /** Cherrygram start */
    private boolean isForMainTabsCG = false;

    public void setForMainTabsCG(boolean cherrygramMainTabs) {
        if (isForMainTabsCG != cherrygramMainTabs) {
            isForMainTabsCG = cherrygramMainTabs;
            requestLayout();
        }
    }

    private void onMeasureMainTabsCG(int widthMeasureSpec, int heightMeasureSpec) {
        int width = MeasureSpec.getSize(widthMeasureSpec);
        final int height = MeasureSpec.getSize(heightMeasureSpec);
        final int tabHeight = height - getPaddingTop() - getPaddingBottom();
        final int tabWidth = dp(!CherrygramAppearanceConfig.INSTANCE.getShowMainTabsTitle() ? 12 : 24);

        if (maxWidthPx > 0 && width > maxWidthPx) {
            width = maxWidthPx;
        }

        final boolean liquid = uz.ksnxdev.calamus.CalamusGlass.isSelected();
        final int maxTotalWidthForTabs = Math.max(0, width - getPaddingLeft() - getPaddingRight());
        final int minTotalWidthForTabs = liquid ? maxTotalWidthForTabs : Math.min(dp(320) / 2, maxTotalWidthForTabs);

        int chosenPass = PASS_TEXT_SIZES_DP.length - 1;
        float lastMeasuredTextSize = -1;
        for (int pass = 0; pass < PASS_TEXT_SIZES_DP.length; pass++) {
            if (PASS_TEXT_SIZES_DP[pass] != lastMeasuredTextSize) {
                measureTabTexts(PASS_TEXT_SIZES_DP[pass]);
                lastMeasuredTextSize = PASS_TEXT_SIZES_DP[pass];
            }
            final int padding = dp(PASS_PADDINGS_DP[pass]);
            float total = 0;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                if (!isViewVisible(getChildAt(a))) continue;
                final float withMargin = tabsTextWidth[a] + padding * 2;
                total += withMargin;
            }
            final boolean fits = total <= maxTotalWidthForTabs;
            if (fits || pass == PASS_TEXT_SIZES_DP.length - 1) {
                chosenPass = pass;
                break;
            }
        }

        applyPassTextSize(chosenPass);

        final int tabPadding = dp(PASS_PADDINGS_DP[chosenPass]);
        final int maxTabTextWidthIfEq = (maxTotalWidthForTabs / Math.max(1, visibleChildCount)) - tabPadding * 2;

        float totalWidth = 0;
        int totalWeight = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            if (!isViewVisible(child)) {
                tabsTextWidth[a] = tabsTextWidthWithMargin[a] = 0;
                tabsWeight[a] = 0;
                continue;
            }

            float baseTabWidth = tabWidth + dp(12) * 2;
            final float w = Math.max(tabsTextWidth[a], baseTabWidth);

            if (w > maxTabTextWidthIfEq) {
                tabsTextWidthWithMargin[a] = w + dp(13) * 2;
            } else {
                tabsTextWidthWithMargin[a] = w + dp(16) * 2;
            }

            tabsWeight[a] = 1;
            totalWidth += tabsTextWidthWithMargin[a];
            totalWeight += tabsWeight[a];
        }

        if (totalWeight == 0) {
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsWeight[a] = isViewVisible(getChildAt(a)) ? 1 : 0;
            }
            totalWeight = visibleChildCount;
        }

        if (totalWidth > maxTotalWidthForTabs) {
            final float m = maxTotalWidthForTabs / totalWidth;
            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] *= m;
            }
        } else if (totalWidth < minTotalWidthForTabs) {

            float targetWidth;

            if (liquid) {
                targetWidth = maxTotalWidthForTabs;
            } else if (visibleChildCount == 1) {
                targetWidth = totalWidth + tabWidth;
                targetWidth = Math.min(targetWidth, maxTotalWidthForTabs * 0.5f);
            } else {
                targetWidth = minTotalWidthForTabs;
            }

            final float growW = targetWidth - totalWidth;
            final float growP = growW / totalWeight;

            for (int a = 0, N = getChildCount(); a < N; a++) {
                tabsTextWidthWithMargin[a] += growP * tabsWeight[a];
            }
        }

        int l = 0;
        for (int a = 0, N = getChildCount(); a < N; a++) {
            if (!isViewVisible(getChildAt(a))) {
                continue;
            }

            tabsWidth[a] = Math.min(Math.round(tabsTextWidthWithMargin[a]), Math.max(0, maxTotalWidthForTabs - l));
            tabsLeftPos[a] = l;
            l += tabsWidth[a];
        }
        setMeasuredDimension(l + getPaddingLeft() + getPaddingRight(), height);
        for (int a = 0, N = getChildCount(); a < N; a++) {
            final View child = getChildAt(a);
            child.measure(
                MeasureSpec.makeMeasureSpec(tabsWidth[a], MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(tabHeight, MeasureSpec.EXACTLY));
        }

        calculateTotalSizesAfterMeasure();
    }

    /** Cherrygram finish */

}
