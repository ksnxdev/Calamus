package uz.ksnxdev.calamus;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Rect;
import android.graphics.RectF;
import android.os.SystemClock;
import android.util.SparseBooleanArray;
import android.view.View;
import android.view.ViewConfiguration;
import androidx.recyclerview.widget.RecyclerView;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Cells.DialogCell;
import org.telegram.ui.Cells.DividerCell;
import org.telegram.ui.Cells.GraySectionCell;
import org.telegram.ui.Cells.HeaderCell;
import org.telegram.ui.Cells.HashtagSearchCell;
import org.telegram.ui.Cells.HintDialogCell;
import org.telegram.ui.Cells.ManageChatUserCell;
import org.telegram.ui.Cells.ProfileSearchCell;
import org.telegram.ui.Cells.SessionCell;
import org.telegram.ui.Cells.SharedAudioCell;
import org.telegram.ui.Cells.SharedDocumentCell;
import org.telegram.ui.Cells.TextCheckCell;
import org.telegram.ui.Cells.TextCell;
import org.telegram.ui.Cells.TextSettingsCell;
import org.telegram.ui.Cells.TopicSearchCell;
import org.telegram.ui.Cells.UserCell;
import org.telegram.ui.Components.RecyclerListView;
import org.telegram.ui.RightSlidingDialogContainer;
import org.telegram.ui.Components.AnimatedFloat;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.UniversalAdapter;
import org.telegram.ui.Components.UItem;
import uz.unnarsx.cherrygram.core.ui.MD3ListAdapter;

import java.util.WeakHashMap;

public final class MaterialCardDecoration extends RecyclerView.ItemDecoration {
    public interface SegmentedRows {
        boolean isMaterialCardPosition(int position);
    }

    private final Theme.ResourcesProvider resourcesProvider;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF bounds = new RectF();
    private final Path path = new Path();
    private final float[] radii = new float[8];
    private final WeakHashMap<View, Press> presses = new WeakHashMap<>();
    private final SparseBooleanArray segmentTypes = new SparseBooleanArray();
    private RecyclerView.Adapter<?> observedAdapter;

    public MaterialCardDecoration() {
        this(null);
    }

    public MaterialCardDecoration(Theme.ResourcesProvider resourcesProvider) {
        this.resourcesProvider = resourcesProvider;
    }

    public boolean isCard(View view, RecyclerListView parent) {
        if (!CalamusMaterial.isEnabled()) return false;
        if (parent.getLayoutManager() instanceof androidx.recyclerview.widget.GridLayoutManager grid && grid.getSpanCount() > 1) return false;
        if (parent.hasMaterialSegmentedRows()) {
            return isSegmentView(view, parent);
        }
        if (view instanceof DialogCell) return true;
        if (parent.hasMaterialSearchRows()) {
            return view instanceof ProfileSearchCell || view instanceof TopicSearchCell
                    || view instanceof HashtagSearchCell || view instanceof TextCell || view instanceof HintDialogCell;
        }
        if (!(view.getLayoutParams() instanceof RecyclerView.LayoutParams)) return false;
        RecyclerView.ViewHolder holder = parent.getChildViewHolder(view);
        if (holder == null || holder.getAdapterPosition() == RecyclerView.NO_POSITION) return false;
        if (parent.getAdapter() instanceof MD3ListAdapter adapter) {
            return adapter.isMaterialCardPosition(holder.getAdapterPosition());
        }
        if (parent.getAdapter() instanceof UniversalAdapter adapter) {
            UItem item = adapter.getItem(holder.getAdapterPosition());
            if (item == null || item.transparent || item.viewType == UniversalAdapter.VIEW_TYPE_SPACE_CG) return false;
        }
        return parent.hasMaterialCardRows() && !(view instanceof HeaderCell)
                && holder.getItemViewType() != UniversalAdapter.VIEW_TYPE_HEADER
                && !UniversalAdapter.isShadow(holder.getItemViewType());
    }

    private boolean isSegmentView(View view, RecyclerListView list) {
        int position = list.getChildAdapterPosition(view);
        if (position == RecyclerView.NO_POSITION) return false;
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        if (adapter instanceof SegmentedRows || adapter instanceof UniversalAdapter || adapter instanceof MD3ListAdapter) {
            return isSegmentPosition(list, position);
        }
        observeAdapter(adapter);
        boolean eligible = !java.util.Objects.equals(view.getTag(), RecyclerListView.TAG_NOT_SECTION)
                && !(view instanceof HeaderCell || view instanceof GraySectionCell || view instanceof DividerCell)
                && (list.hasSections() ? list.isMaterialSectionItem(view) : isStandardRow(view));
        segmentTypes.put(adapter.getItemViewType(position), eligible);
        return eligible;
    }

    private boolean isSegmentPosition(RecyclerListView list, int position) {
        RecyclerView.Adapter<?> adapter = list.getAdapter();
        if (adapter == null || position < 0 || position >= adapter.getItemCount()) return false;
        if (adapter instanceof SegmentedRows rows) return rows.isMaterialCardPosition(position);
        if (adapter instanceof MD3ListAdapter rows) return rows.isMaterialCardPosition(position);
        if (adapter instanceof UniversalAdapter rows) {
            UItem item = rows.getItem(position);
            return item != null && !item.transparent && item.viewType != UniversalAdapter.VIEW_TYPE_HEADER
                    && item.viewType != UniversalAdapter.VIEW_TYPE_BLACK_HEADER && item.viewType != UniversalAdapter.VIEW_TYPE_LARGE_HEADER
                    && item.viewType != UniversalAdapter.VIEW_TYPE_SPACE_CG && !UniversalAdapter.isShadow(item.viewType)
                    && item.viewType != UniversalAdapter.VIEW_TYPE_FULLSCREEN_CUSTOM && item.viewType != UniversalAdapter.VIEW_TYPE_CUSTOM;
        }
        View neighbor = list.findViewByPosition(position);
        if (neighbor != null) return isSegmentView(neighbor, list);
        observeAdapter(adapter);
        return segmentTypes.get(adapter.getItemViewType(position));
    }

    private void observeAdapter(RecyclerView.Adapter<?> adapter) {
        if (observedAdapter != adapter) {
            observedAdapter = adapter;
            segmentTypes.clear();
        }
    }

    private boolean isStandardRow(View view) {
        return view instanceof UserCell || view instanceof ManageChatUserCell || view instanceof SessionCell
                || view instanceof ProfileSearchCell || view instanceof TopicSearchCell || view instanceof HashtagSearchCell
                || view instanceof DialogCell || view instanceof TextCell || view instanceof TextSettingsCell
                || view instanceof TextCheckCell || view instanceof SharedDocumentCell || view instanceof SharedAudioCell;
    }

    private boolean areNeighbors(RecyclerListView list, int position, int neighbor) {
        if (!isSegmentPosition(list, neighbor)) return false;
        return !(list.getAdapter() instanceof RecyclerListView.SectionsAdapter sections)
                || sections.getSectionForPosition(position) == sections.getSectionForPosition(neighbor);
    }

    @Override
    public void getItemOffsets(Rect out, View view, RecyclerView parent, RecyclerView.State state) {
        out.setEmpty();
        if (!(parent instanceof RecyclerListView list) || !isCard(view, list)) return;
        if (view instanceof HintDialogCell) {
            out.set(AndroidUtilities.dp(3), AndroidUtilities.dp(4), AndroidUtilities.dp(3), AndroidUtilities.dp(4));
            return;
        }
        boolean segmented = list.hasMaterialSegmentedRows();
        int horizontal = parent.getAdapter() instanceof MD3ListAdapter || segmented && list.isMaterialSectionItem(view)
                || view instanceof DialogCell cell && cell.collapsed ? 0 : AndroidUtilities.dp(16);
        int vertical = AndroidUtilities.dp(segmented ? 1 : 2);
        out.set(horizontal, vertical, horizontal, vertical);
    }

    public int clip(Canvas canvas, View child, RecyclerListView list) {
        return clip(canvas, child, list, true);
    }

    public int clipSelector(Canvas canvas, View child, RecyclerListView list) {
        return clip(canvas, child, list, false);
    }

    private int clip(Canvas canvas, View child, RecyclerListView list, boolean fill) {
        int save = canvas.save();
        float x = fill ? child.getX() : child.getLeft();
        float y = fill ? child.getY() : child.getTop();
        bounds.set(x, y, x + child.getWidth(), y + child.getHeight());
        boolean forumRail = child instanceof DialogCell cell && cell.collapsed;
        if (forumRail) {
            int inset = AndroidUtilities.dp(3);
            bounds.left += inset;
            bounds.right = Math.min(bounds.right, AndroidUtilities.dp(RightSlidingDialogContainer.getRightPaddingSize())) - inset;
        }
        float top = AndroidUtilities.dp(16);
        float bottom = top;
        boolean segmented = list.hasMaterialSegmentedRows();
        if (segmented) {
            int position = list.getChildAdapterPosition(child);
            if (position != RecyclerView.NO_POSITION) {
                float pressed = pressProgress(child, list);
                float round = AndroidUtilities.dp(14);
                float outer = AndroidUtilities.lerp(AndroidUtilities.dp(24), round, pressed);
                float inner = AndroidUtilities.lerp(AndroidUtilities.dp(4), round, pressed);
                boolean hasPrevious = areNeighbors(list, position, position - 1);
                boolean hasNext = areNeighbors(list, position, position + 1);
                if (!hasPrevious && !hasNext) {
                    top = bottom = CalamusMaterial.singleCardRadius(bounds.height(), pressed);
                } else {
                    top = hasPrevious ? inner : outer;
                    bottom = hasNext ? inner : outer;
                }
            }
        }
        path.rewind();
        if (segmented) {
            radii[0] = radii[1] = radii[2] = radii[3] = top;
            radii[4] = radii[5] = radii[6] = radii[7] = bottom;
            path.addRoundRect(bounds, radii, Path.Direction.CW);
        } else {
            path.addRoundRect(bounds, top, bottom, Path.Direction.CW);
            if (!forumRail || !fill) canvas.clipPath(path);
        }
        if (fill) {
            paint.setColor(Theme.getColor(Theme.key_dialogBackground, segmented ? resourcesProvider : null));
            paint.setAlpha(Math.round(255 * child.getAlpha()));
            if (segmented) {
                canvas.drawPath(path, paint);
            } else {
                canvas.drawRoundRect(bounds, top, bottom, paint);
            }
        }
        if (segmented) canvas.clipPath(path);
        return save;
    }

    public void animateTap(View child, RecyclerListView list) {
        if (!list.hasMaterialSegmentedRows() || !child.isEnabled() || !isCard(child, list)) return;
        Press press = presses.computeIfAbsent(child, view -> new Press(list));
        press.holdUntil = SystemClock.uptimeMillis() + ViewConfiguration.getPressedStateDuration();
        press.progress.set(1f, true);
        list.invalidate();
        list.postInvalidateDelayed(ViewConfiguration.getPressedStateDuration());
    }

    private float pressProgress(View child, RecyclerListView list) {
        Press press = presses.get(child);
        if (press == null) {
            if (!child.isPressed()) return 0f;
            press = new Press(list);
            presses.put(child, press);
        }
        boolean pressed = child.isPressed() || SystemClock.uptimeMillis() < press.holdUntil;
        float progress = press.progress.set(pressed);
        if (!pressed && !press.progress.isInProgress()) presses.remove(child);
        return progress;
    }

    private static final class Press {
        final AnimatedFloat progress;
        long holdUntil;

        Press(RecyclerListView list) {
            progress = new AnimatedFloat(0f, list::postInvalidateOnAnimation, 0, 115, CubicBezierInterpolator.EASE_OUT);
        }
    }
}
