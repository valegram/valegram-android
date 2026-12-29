/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Cells;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.util.TypedValue;
import android.view.Gravity;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.TextView;

import androidx.annotation.NonNull;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.ActionBar.ThemeBind;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.utils.grid.GridZoomCell;

public class PhotoAttachPermissionCell extends FrameLayout implements GridZoomCell {

    private final Theme.ResourcesProvider resourcesProvider;
    public static final int TYPE_CAMERA = 2;

    private ImageView imageView;
    private ImageView imageView2;
    private TextView textView;
    private int itemSize;
    private int type;
    private float zoomScale = 1f;

    public PhotoAttachPermissionCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context);
        this.resourcesProvider = resourcesProvider;

        imageView = new ImageView(context);
        imageView.setScaleType(ImageView.ScaleType.CENTER);
        ThemeBind.colorFilter(imageView, Theme.key_chat_attachPermissionImage, resourcesProvider, PorterDuff.Mode.MULTIPLY);
        addView(imageView, LayoutHelper.createFrame(44, 44, Gravity.CENTER, 5, 0, 0, 27));

        imageView2 = new ImageView(context);
        imageView2.setScaleType(ImageView.ScaleType.CENTER);
        ThemeBind.colorFilter(imageView2, Theme.key_chat_attachPermissionMark, resourcesProvider, PorterDuff.Mode.MULTIPLY);
        addView(imageView2, LayoutHelper.createFrame(44, 44, Gravity.CENTER, 5, 0, 0, 27));
        imageView2.setVisibility(GONE);

        textView = new TextView(context);
        ThemeBind.textColor(textView, Theme.key_chat_attachPermissionText, resourcesProvider);
        textView.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 12);
        textView.setGravity(Gravity.CENTER);
        addView(textView, LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 5, 13, 5, 0));

        itemSize = AndroidUtilities.dp(80);
    }

    public void setItemSize(int size) {
        itemSize = size;
    }

    public void setIconColor(int key) {
        ThemeBind.colorFilter(imageView, key, resourcesProvider, PorterDuff.Mode.MULTIPLY);
    }

    public void setType(int type) {
        this.type = type;
        if (type == 0) {
            imageView.setImageResource(R.drawable.permissions_camera1);
            imageView2.setImageResource(R.drawable.permissions_camera2);
            textView.setText(LocaleController.getString(R.string.CameraPermissionText));

            imageView.setLayoutParams(LayoutHelper.createFrame(44, 44, Gravity.CENTER, 5, 0, 0, 27));
            imageView2.setLayoutParams(LayoutHelper.createFrame(44, 44, Gravity.CENTER, 5, 0, 0, 27));
        } else if (type == TYPE_CAMERA) {
            imageView.setImageResource(R.drawable.outline_attach_camera_24);
            imageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
            textView.setText(LocaleController.getString(R.string.VoipCamera));

            imageView.setLayoutParams(LayoutHelper.createFrame(32, 32, Gravity.CENTER, 0, 0, 0, 8));
            textView.setLayoutParams(LayoutHelper.createFrame(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER, 5, 17, 5, 0));
        } else {
            imageView.setImageResource(R.drawable.permissions_gallery1);
            imageView2.setImageResource(R.drawable.permissions_gallery2);
            textView.setText(LocaleController.getString(R.string.GalleryPermissionText));

            imageView.setLayoutParams(LayoutHelper.createFrame(44, 44, Gravity.CENTER, 0, 0, 2, 27));
            imageView2.setLayoutParams(LayoutHelper.createFrame(44, 44, Gravity.CENTER, 0, 0, 2, 27));
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        // a square as wide as the grid lays it out; the grid's gaps are its decoration's insets
        final int size = MeasureSpec.getMode(widthMeasureSpec) == MeasureSpec.EXACTLY ? MeasureSpec.getSize(widthMeasureSpec) : itemSize;
        final boolean iconOnly = type != TYPE_CAMERA && size < AndroidUtilities.dp(80);
        textView.setAlpha(iconOnly ? 0f : 1f);
        imageView.setTranslationY(iconOnly ? AndroidUtilities.dp(27) : 0);
        imageView2.setTranslationY(iconOnly ? AndroidUtilities.dp(27) : 0);
        super.onMeasure(MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY));
    }

    @Override
    public void setZoomScale(float scale, float markScale) {
        if (scale > 0f && zoomScale != scale) {
            zoomScale = scale;
            invalidate();
        }
    }

    @Override
    protected void dispatchDraw(@NonNull Canvas canvas) {
        canvas.save();
        canvas.scale(1f / zoomScale, 1f / zoomScale, getWidth() / 2f, getHeight() / 2f);
        super.dispatchDraw(canvas);
        canvas.restore();
    }

    private int getThemedColor(int key) {
        return Theme.getColor(key, resourcesProvider);
    }
}
