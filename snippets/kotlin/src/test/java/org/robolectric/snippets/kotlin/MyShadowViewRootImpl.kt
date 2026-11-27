package org.robolectric.snippets.kotlin

import android.graphics.Insets
import android.view.WindowInsets
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.annotation.RealObject
import org.robolectric.shadows.ShadowViewRootImpl
import org.robolectric.util.reflector.Direct
import org.robolectric.util.reflector.ForType
import org.robolectric.util.reflector.Reflector.reflector

// --8<-- [start:hidden_shadow_class]
@Implements(className = "android.view.ViewRootImpl", isInAndroidSdk = false)
class MyShadowViewRootImpl : ShadowViewRootImpl() {
  @RealObject private lateinit var realViewRootImpl: Any

  @Implementation
  protected fun getWindowInsets(forceConstruct: Boolean): WindowInsets {
    val insets =
      reflector(ViewRootImplReflector::class.java, realViewRootImpl).getWindowInsets(forceConstruct)
    return WindowInsets.Builder(insets)
      .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 48, 0, 0))
      .build()
  }

  @ForType(className = "android.view.ViewRootImpl")
  internal interface ViewRootImplReflector {
    @Direct fun getWindowInsets(forceConstruct: Boolean): WindowInsets
  }
}
// --8<-- [end:hidden_shadow_class]
