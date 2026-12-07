package org.robolectric.snippets.java;

import static org.robolectric.util.reflector.Reflector.reflector;

import android.graphics.Insets;
import android.view.WindowInsets;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.annotation.RealObject;
import org.robolectric.shadows.ShadowViewRootImpl;
import org.robolectric.util.reflector.Direct;
import org.robolectric.util.reflector.ForType;

// --8<-- [start:hidden_shadow_class]
@Implements(className = "android.view.ViewRootImpl", isInAndroidSdk = false)
public class MyShadowViewRootImpl extends ShadowViewRootImpl {
  @RealObject private Object realViewRootImpl;

  @Implementation
  protected WindowInsets getWindowInsets(boolean forceConstruct) {
    WindowInsets insets =
        reflector(ViewRootImplReflector.class, realViewRootImpl).getWindowInsets(forceConstruct);
    return new WindowInsets.Builder(insets)
        .setInsets(WindowInsets.Type.statusBars(), Insets.of(0, 48, 0, 0))
        .build();
  }

  @ForType(className = "android.view.ViewRootImpl")
  interface ViewRootImplReflector {
    @Direct
    WindowInsets getWindowInsets(boolean forceConstruct);
  }
}
// --8<-- [end:hidden_shadow_class]
