/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.util.{Locale, MissingResourceException, ResourceBundle}

/** Scala Native port of `java.util.logging.Level`.
  *
  * Every constructed level is registered (like the JDK's `KnownLevel`) so that
  * [[Level.parse]] finds custom levels by name and by value. Equality and hash
  * code follow the JDK: two levels are equal when their `intValue`s are equal.
  */
@SerialVersionUID(-8176160795706313070L)
class Level protected (
    private val name: String,
    private val value: Int,
    private val resourceBundleName: String
) extends java.io.Serializable {

  if (name == null) throw new NullPointerException()
  Level.register(this)

  protected def this(name: String, value: Int) = this(name, value, null)

  /** Return the level's localization resource bundle name, or null. */
  def getResourceBundleName(): String = resourceBundleName

  /** Return the non-localized string name of the Level. */
  def getName(): String = name

  /** Return the localized string name of the Level for the current default
    * locale. If no localization information is available, the non-localized
    * name is returned.
    */
  def getLocalizedName(): String = {
    if (resourceBundleName == null) name
    else {
      try {
        val rb =
          ResourceBundles.getBundle(resourceBundleName, Locale.getDefault())
        val localized = rb.getString(name)
        if (localized == null) name else localized
      } catch {
        case _: MissingResourceException => name
        case _: Exception                => name
      }
    }
  }

  /** Used by `SimpleFormatter` (JDK: `getLocalizedLevelName`). */
  private[logging] final def getLocalizedLevelName(): String =
    getLocalizedName()

  /** Returns a string representation of this Level: its name. */
  override final def toString(): String = name

  /** Get the integer value for this level. */
  final def intValue(): Int = value

  /** Compare two objects for value equality. */
  override def equals(ox: Any): Boolean = ox match {
    case lx: Level => lx.value == this.value
    case _         => false
  }

  /** Generate a hashcode. */
  override def hashCode(): Int = this.value
}

object Level {
  private val SYSTEM_LOGGER_BUNDLE = "sun.util.logging.resources.logging"

  // Registry of every level ever constructed, in construction order (the
  // JDK's KnownLevel lists). Guarded by `known`.
  private val known = new java.util.ArrayList[Level]()

  private def register(l: Level): Unit = known.synchronized {
    known.add(l)
    ()
  }

  /** OFF is a special level that can be used to turn off logging. */
  val OFF: Level = new Level("OFF", Int.MaxValue, SYSTEM_LOGGER_BUNDLE)

  /** SEVERE is a message level indicating a serious failure. */
  val SEVERE: Level = new Level("SEVERE", 1000, SYSTEM_LOGGER_BUNDLE)

  /** WARNING is a message level indicating a potential problem. */
  val WARNING: Level = new Level("WARNING", 900, SYSTEM_LOGGER_BUNDLE)

  /** INFO is a message level for informational messages. */
  val INFO: Level = new Level("INFO", 800, SYSTEM_LOGGER_BUNDLE)

  /** CONFIG is a message level for static configuration messages. */
  val CONFIG: Level = new Level("CONFIG", 700, SYSTEM_LOGGER_BUNDLE)

  /** FINE is a message level providing tracing information. */
  val FINE: Level = new Level("FINE", 500, SYSTEM_LOGGER_BUNDLE)

  /** FINER indicates a fairly detailed tracing message. */
  val FINER: Level = new Level("FINER", 400, SYSTEM_LOGGER_BUNDLE)

  /** FINEST indicates a highly detailed tracing message. */
  val FINEST: Level = new Level("FINEST", 300, SYSTEM_LOGGER_BUNDLE)

  /** ALL indicates that all messages should be logged. */
  val ALL: Level = new Level("ALL", Int.MinValue, SYSTEM_LOGGER_BUNDLE)

  private def findByName(name: String): Level = known.synchronized {
    var i = 0
    while (i < known.size()) {
      val l = known.get(i)
      if (l.name == name) return l
      i += 1
    }
    null
  }

  private def findByValue(value: Int): Level = known.synchronized {
    var i = 0
    while (i < known.size()) {
      val l = known.get(i)
      if (l.value == value) return l
      i += 1
    }
    null
  }

  private def findByLocalizedName(name: String): Level = {
    val snapshot = known.synchronized(new java.util.ArrayList[Level](known))
    var i = 0
    while (i < snapshot.size()) {
      val l = snapshot.get(i)
      if (l.getLocalizedName() == name) return l
      i += 1
    }
    null
  }

  // JDK: Level.findLevel -- like parse, but returns null instead of throwing.
  private[logging] def findLevel(name: String): Level = {
    if (name == null) throw new NullPointerException()
    try parse(name)
    catch { case _: IllegalArgumentException => null }
  }

  /** Parse a level name string into a Level.
    *
    * The argument string may consist of either a level name or an integer
    * value. For example "SEVERE", "1000".
    *
    * @throws NullPointerException
    *   if the name is null
    * @throws IllegalArgumentException
    *   if the value is not valid
    */
  def parse(name: String): Level = {
    // Check that name is not null.
    name.length()

    // Look for a known Level with the given non-localized name.
    var level = findByName(name)
    if (level != null) return level

    // Now, check if the given name is an integer.  If so,
    // first look for a Level with the given value and then
    // if necessary create one.
    try {
      val x = Integer.parseInt(name)
      level = findByValue(x)
      if (level == null) {
        // add new Level
        level = new Level(name, x)
      }
      return level
    } catch {
      case _: NumberFormatException =>
      // Not an integer.
      // Drop through.
    }

    // Finally, look for a known level with the given localized name,
    // in the current default locale.
    level = findByLocalizedName(name)
    if (level != null) return level

    // OK, we've tried everything and failed
    throw new IllegalArgumentException("Bad level \"" + name + "\"")
  }
}
