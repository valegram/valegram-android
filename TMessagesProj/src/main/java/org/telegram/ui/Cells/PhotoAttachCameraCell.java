/*
 * This is the source code of Telegram for Android v. 5.x.x.
 * It is licensed under GNU GPL v. 2 or later.
 * You should have received a copy of the license in this archive (see LICENSE).
 *
 * Copyright Nikolai Kudashov, 2013-2018.
 */

package org.telegram.ui.Cells;

import android.content.Context;

import org.telegram.ui.ActionBar.Theme;

public class PhotoAttachCameraCell extends PhotoAttachPermissionCell {

    public PhotoAttachCameraCell(Context context, Theme.ResourcesProvider resourcesProvider) {
        super(context, resourcesProvider);
        setFocusable(true);
        setType(TYPE_CAMERA);
    }
}
