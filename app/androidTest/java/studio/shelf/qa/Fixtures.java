package studio.shelf.qa;

import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.database.MatrixCursor;
import android.net.Uri;
import android.os.ParcelFileDescriptor;
import android.provider.OpenableColumns;
import java.io.*;

public final class Fixtures extends ContentProvider {
  @Override
  public boolean onCreate() {
    return true;
  }

  private String name(Uri uri) throws FileNotFoundException {
    String s = uri.getLastPathSegment();
    if ("cover.mp3".equals(s) || "words.lrc".equals(s)) return s;
    throw new FileNotFoundException();
  }

  @Override
  public String getType(Uri uri) {
    return uri.toString().endsWith(".mp3") ? "audio/mpeg" : "text/plain";
  }

  @Override
  public ParcelFileDescriptor openFile(Uri uri, String mode) throws FileNotFoundException {
    if (!"r".equals(mode)) throw new FileNotFoundException("Read-only fixture");
    String n = name(uri);
    File file = new File(getContext().getCacheDir(), n);
    synchronized (this) {
      if (!file.exists()) {
        try (InputStream in = getContext().getAssets().open(n);
            FileOutputStream out = new FileOutputStream(file)) {
          byte[] bytes = new byte[8192];
          int read;
          while ((read = in.read(bytes)) != -1) out.write(bytes, 0, read);
        } catch (IOException ex) {
          throw new FileNotFoundException(ex.toString());
        }
      }
    }
    return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY);
  }

  @Override
  public Cursor query(Uri uri, String[] projection, String sel, String[] args, String sort) {
    String[] columns =
        projection != null
            ? projection
            : new String[] {OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE};
    MatrixCursor cursor = new MatrixCursor(columns);
    MatrixCursor.RowBuilder row = cursor.newRow();
    for (String c : columns)
      row.add(OpenableColumns.DISPLAY_NAME.equals(c) ? uri.getLastPathSegment() : null);
    return cursor;
  }

  @Override
  public Uri insert(Uri uri, ContentValues values) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int delete(Uri uri, String selection, String[] args) {
    throw new UnsupportedOperationException();
  }

  @Override
  public int update(Uri uri, ContentValues v, String sel, String[] args) {
    throw new UnsupportedOperationException();
  }
}
