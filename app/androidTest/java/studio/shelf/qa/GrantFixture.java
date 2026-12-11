package studio.shelf.qa;

import android.app.Activity;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;

public final class GrantFixture extends Activity {
  @Override
  public void onCreate(Bundle saved) {
    super.onCreate(saved);
    for (String file : new String[] {"cover.mp3", "words.lrc"})
      grantUriPermission(
          "studio.shelf.player",
          Uri.parse("content://studio.shelf.qa.samples/" + file),
          Intent.FLAG_GRANT_READ_URI_PERMISSION);
    finish();
  }
}
