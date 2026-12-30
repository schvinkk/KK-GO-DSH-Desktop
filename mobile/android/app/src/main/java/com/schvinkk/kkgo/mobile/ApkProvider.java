package com.schvinkk.kkgo.mobile;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.Environment;
import android.os.ParcelFileDescriptor;
import android.provider.MediaStore;

import java.io.File;
import java.io.FileNotFoundException;

/**
 * 仅用于把 KK Go 自己下载的更新 APK 安全地交给系统安装器读取的 ContentProvider。
 *
 * 不依赖 AndroidX FileProvider：exported=false + grantUriPermissions=true，
 * 只允许读取应用外置下载目录下文件名符合 KKGo-Mobile-<version>.apk 的文件，杜绝路径穿越。
 */
public class ApkProvider extends ContentProvider {

    static final String AUTHORITY = "com.schvinkk.kkgo.mobile.apkprovider";

    static Uri uriFor(String apkName) {
        return new Uri.Builder().scheme("content").authority(AUTHORITY).appendPath(apkName).build();
    }

    private File resolve(Uri uri) {
        if (uri == null) return null;
        String name = uri.getLastPathSegment();
        if (name == null || !name.matches("KKGo-Mobile-[0-9]+(\\.[0-9]+)*\\.apk")) return null;
        Context ctx = getContext();
        if (ctx == null) return null;
        File dir = ctx.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS);
        if (dir == null) dir = ctx.getFilesDir();
        if (dir == null) return null;
        return new File(dir, name);
    }

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs, String sortOrder) {
        File f = resolve(uri);
        if (f == null || !f.exists()) return null;
        String[] cols = projection != null && projection.length > 0
                ? projection
                : new String[]{MediaStore.MediaColumns.DISPLAY_NAME, MediaStore.MediaColumns.SIZE};
        MatrixCursor cursor = new MatrixCursor(cols, 1);
        Object[] row = new Object[cols.length];
        for (int i = 0; i < cols.length; i++) {
            if (MediaStore.MediaColumns.DISPLAY_NAME.equals(cols[i])) row[i] = f.getName();
            else if (MediaStore.MediaColumns.SIZE.equals(cols[i])) row[i] = f.length();
            else row[i] = null;
        }
        cursor.addRow(row);
        return cursor;
    }

    @Override
    public String getType(Uri uri) {
        return "application/vnd.android.package-archive";
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        return null;
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        return 0;
    }

    @Override
    public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
        File f = resolve(uri);
        if (f == null || !f.exists()) throw new FileNotFoundException("APK not found");
        return ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY);
    }
}
