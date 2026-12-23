/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.util.{Locale, MissingResourceException, ResourceBundle}

/** Stands in for `ResourceBundle.getBundle` in this logging shim. Scala Native's javalib has a
  * `ResourceBundle` without `getBundle` (scala-native#5338), and a shadowing `ResourceBundle` in
  * this library would lose to javalib's in users' builds, where javalib comes first on the
  * classpath. No bundle can be loaded on Scala Native, so this throws what `getBundle` throws for a
  * missing bundle, and callers fall back to unlocalized text as they do on the JDK.
  */
private[logging] object ResourceBundles {
  def getBundle(baseName: String, locale: Locale): ResourceBundle =
    throw new MissingResourceException(
      s"Resource bundle not available on Scala Native: $baseName",
      baseName,
      ""
    )
}
