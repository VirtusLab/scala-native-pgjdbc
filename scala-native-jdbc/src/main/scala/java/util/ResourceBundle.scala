package java.util

/** Minimal stub for ResourceBundle. On Scala Native we don't have i18n resource
  * bundles, so getBundle always throws MissingResourceException (which GT
  * catches and falls back to untranslated messages).
  */
abstract class ResourceBundle {
  def getString(key: String): String
  def getObject(key: String): AnyRef
  def getKeys(): java.util.Enumeration[String]
}

object ResourceBundle {
  def getBundle(baseName: String): ResourceBundle =
    throw new MissingResourceException(
      s"Resource bundle not available on Scala Native: $baseName",
      baseName,
      ""
    )

  def getBundle(baseName: String, locale: Locale): ResourceBundle =
    throw new MissingResourceException(
      s"Resource bundle not available on Scala Native: $baseName",
      baseName,
      ""
    )

  def getBundle(
      baseName: String,
      locale: Locale,
      loader: ClassLoader
  ): ResourceBundle =
    throw new MissingResourceException(
      s"Resource bundle not available on Scala Native: $baseName",
      baseName,
      ""
    )
}
