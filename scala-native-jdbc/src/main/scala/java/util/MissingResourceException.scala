package java.util

class MissingResourceException(message: String, className: String, key: String)
    extends RuntimeException(message) {
  def getClassName(): String = className
  def getKey(): String = key
}
