package org.robolectric.snippets.kotlin

import android.graphics.Insets
import android.os.Build
import android.view.WindowInsets
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
class MyShadowViewRootImplTest {
  @Test
  @Config(shadows = [MyShadowViewRootImpl::class], sdk = [Build.VERSION_CODES.R])
  fun customHiddenShadow_overridesWindowInsets() {
    Robolectric.buildActivity(MyActivity::class.java).use { controller ->
      controller.setup()
      val insets = controller.get().window.decorView.rootWindowInsets
      assertEquals(Insets.of(0, 48, 0, 0), insets.getInsets(WindowInsets.Type.statusBars()))
    }
  }
}
