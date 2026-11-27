package org.robolectric.snippets.java;

import static org.junit.Assert.assertEquals;

import android.graphics.Insets;
import android.os.Build;
import android.view.WindowInsets;
import androidx.test.ext.junit.runners.AndroidJUnit4;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

@RunWith(AndroidJUnit4.class)
public class MyShadowViewRootImplTest {
  @Test
  @Config(shadows = MyShadowViewRootImpl.class, sdk = Build.VERSION_CODES.R)
  public void customHiddenShadow_overridesWindowInsets() {
    try (ActivityController<MyActivity> controller = Robolectric.buildActivity(MyActivity.class)) {
      controller.setup();
      WindowInsets insets = controller.get().getWindow().getDecorView().getRootWindowInsets();
      assertEquals(Insets.of(0, 48, 0, 0), insets.getInsets(WindowInsets.Type.statusBars()));
    }
  }
}
