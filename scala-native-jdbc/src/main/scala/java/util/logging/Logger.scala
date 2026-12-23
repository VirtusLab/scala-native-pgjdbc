/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.util.{Locale, MissingResourceException, ResourceBundle}
import java.util.concurrent.CopyOnWriteArrayList
import java.util.function.Supplier

/** Scala Native port of `java.util.logging.Logger`.
  *
  * Loggers are normally named, using a hierarchical dot-separated namespace,
  * and are created and cached through [[Logger.getLogger]] (backed by the
  * [[LogManager]]). Each Logger keeps track of a "parent" Logger, which is its
  * nearest existing ancestor in the namespace; the root logger is named "".
  *
  * Each Logger has a Level; if it is null the effective level is inherited
  * from the parent (and ultimately from the root logger, INFO by default). The
  * effective level value is cached and propagated to child loggers when a
  * level changes, as in the JDK, so `isLoggable` is a single field read.
  *
  * On each logging call the Logger checks the effective level, then any
  * Filter, and then publishes the LogRecord to its own handlers and, while
  * `useParentHandlers` is true, to the handlers of its ancestors.
  */
class Logger private[logging] (
    private val name: String,
    resourceBundleName0: String,
    manager0: LogManager,
    // true when constructed by LogManager itself, which passes itself
    // explicitly while it is still being initialized
    private[logging] val isSystemLogger: Boolean
) {
  @volatile private[logging] var manager: LogManager =
    if (manager0 != null) manager0 else LogManager.getLogManager()

  private val handlers = new CopyOnWriteArrayList[Handler]()
  @volatile private var useParentHandlers: Boolean = true
  @volatile private var filter: Filter = null
  @volatile private var levelObject: Level = null
  @volatile private var levelValue: Int = Level.INFO.intValue()

  // resource bundle info, guarded by `this`
  @volatile private var catalogName: String = null
  @volatile private var catalog: ResourceBundle = null

  // tree links, guarded by Logger.treeLock
  @volatile private var parent: Logger = null
  private var kids: java.util.ArrayList[Logger] = null

  private[logging] var anonymous: Boolean = false

  setupResourceInfo(resourceBundleName0)

  /** Protected method to construct a logger for a named subsystem.
    *
    * The logger will be initially configured with a null Level and with
    * useParentHandlers set to true.
    *
    * @param name
    *   A name for the logger. This should be a dot-separated name and should
    *   normally be based on the package name or class name of the subsystem,
    *   such as java.net or javax.swing. It may be null for anonymous Loggers.
    * @param resourceBundleName
    *   name of ResourceBundle to be used for localizing messages for this
    *   logger. May be null if none of the messages require localization.
    * @throws MissingResourceException
    *   if the resourceBundleName is non-null and no corresponding resource can
    *   be found.
    */
  protected def this(name: String, resourceBundleName: String) =
    this(name, resourceBundleName, null, false)

  // ---------------------------------------------------------------------
  // Configuration
  // ---------------------------------------------------------------------

  /** Set a filter to control output on this Logger. */
  @throws[SecurityException]
  def setFilter(newFilter: Filter): Unit = {
    checkPermission()
    filter = newFilter
  }

  /** Get the current filter for this Logger. */
  def getFilter(): Filter = filter

  // ---------------------------------------------------------------------
  // Start of convenience methods WITHOUT className and methodName
  // ---------------------------------------------------------------------

  /** Log a LogRecord.
    *
    * All the other logging methods in this class call through this method to
    * actually perform any logging.
    */
  def log(record: LogRecord): Unit = {
    if (!isLoggable(record.getLevel())) {
      return
    }
    val theFilter = filter
    if (theFilter != null && !theFilter.isLoggable(record)) {
      return
    }

    // Post the LogRecord to all our Handlers, and then to
    // our parents' handlers, all the way up the tree.

    var logger = this
    while (logger != null) {
      val loggerHandlers = logger.accessCheckedHandlers()
      var i = 0
      while (i < loggerHandlers.length) {
        loggerHandlers(i).publish(record)
        i += 1
      }

      val useParentHdls = logger.useParentHandlers

      if (!useParentHdls) {
        logger = null
      } else {
        logger = logger.parent
      }
    }
  }

  // private support method for logging.
  // We fill in the logger name, resource bundle name, and
  // resource bundle and then call "void log(LogRecord)".
  private def doLog(lr: LogRecord): Unit = {
    lr.setLoggerName(name)
    var target: Logger = this
    var done = false
    while (!done && target != null) {
      val rb = target.catalog
      if (rb != null) {
        lr.setResourceBundleName(target.catalogName)
        lr.setResourceBundle(rb)
        done = true
      } else {
        target = target.parent
      }
    }
    log(lr)
  }

  /** Log a message, with no arguments. */
  def log(level: Level, msg: String): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    doLog(lr)
  }

  /** Log a message, which is only to be constructed if the logging level is
    * such that the message will actually be logged.
    */
  def log(level: Level, msgSupplier: Supplier[String]): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msgSupplier.get())
    doLog(lr)
  }

  /** Log a message, with one object parameter. */
  def log(level: Level, msg: String, param1: AnyRef): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    val params = scala.Array[AnyRef](param1)
    lr.setParameters(params)
    doLog(lr)
  }

  /** Log a message, with an array of object arguments. */
  def log(level: Level, msg: String, params: scala.Array[AnyRef]): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setParameters(params)
    doLog(lr)
  }

  /** Log a message, with associated Throwable information. */
  def log(level: Level, msg: String, thrown: Throwable): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setThrown(thrown)
    doLog(lr)
  }

  /** Log a lazily constructed message, with associated Throwable information.
    */
  def log(level: Level, thrown: Throwable, msgSupplier: Supplier[String]): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msgSupplier.get())
    lr.setThrown(thrown)
    doLog(lr)
  }

  // ---------------------------------------------------------------------
  // Start of convenience methods WITH className and methodName
  // ---------------------------------------------------------------------

  /** Log a message, specifying source class and method, with no arguments. */
  def logp(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      msg: String
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    doLog(lr)
  }

  /** Log a lazily constructed message, specifying source class and method,
    * with no arguments.
    */
  def logp(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      msgSupplier: Supplier[String]
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msgSupplier.get())
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    doLog(lr)
  }

  /** Log a message, specifying source class and method, with a single object
    * parameter to the log message.
    */
  def logp(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      msg: String,
      param1: AnyRef
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    val params = scala.Array[AnyRef](param1)
    lr.setParameters(params)
    doLog(lr)
  }

  /** Log a message, specifying source class and method, with an array of
    * object arguments.
    */
  def logp(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      msg: String,
      params: scala.Array[AnyRef]
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setParameters(params)
    doLog(lr)
  }

  /** Log a message, specifying source class and method, with associated
    * Throwable information.
    */
  def logp(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      msg: String,
      thrown: Throwable
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setThrown(thrown)
    doLog(lr)
  }

  /** Log a lazily constructed message, specifying source class and method,
    * with associated Throwable information.
    */
  def logp(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      thrown: Throwable,
      msgSupplier: Supplier[String]
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msgSupplier.get())
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setThrown(thrown)
    doLog(lr)
  }

  // ---------------------------------------------------------------------
  // Start of convenience methods WITH className, methodName and bundle name.
  // ---------------------------------------------------------------------

  // Private support method for logging for "logrb" methods.
  // We fill in the logger name, resource bundle name, and
  // resource bundle and then call "void log(LogRecord)".
  private def doLog(lr: LogRecord, rbname: String): Unit = {
    lr.setLoggerName(name)
    if (rbname != null) {
      lr.setResourceBundleName(rbname)
      lr.setResourceBundle(findResourceBundle(rbname))
    }
    log(lr)
  }

  // Private support method for logging for "logrb" methods.
  private def doLog(lr: LogRecord, rb: ResourceBundle): Unit = {
    lr.setLoggerName(name)
    if (rb != null) {
      lr.setResourceBundleName(rb.getBaseBundleName())
      lr.setResourceBundle(rb)
    }
    log(lr)
  }

  /** Log a message, specifying source class, method, and resource bundle name
    * with no arguments.
    */
  @deprecated("Use logrb(Level, String, String, ResourceBundle, String, Object...)", "8")
  def logrb(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      bundleName: String,
      msg: String
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    doLog(lr, bundleName)
  }

  /** Log a message, specifying source class, method, and resource bundle name,
    * with a single object parameter to the log message.
    */
  @deprecated("Use logrb(Level, String, String, ResourceBundle, String, Object...)", "8")
  def logrb(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      bundleName: String,
      msg: String,
      param1: AnyRef
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    val params = scala.Array[AnyRef](param1)
    lr.setParameters(params)
    doLog(lr, bundleName)
  }

  /** Log a message, specifying source class, method, and resource bundle name,
    * with an array of object arguments.
    */
  @deprecated("Use logrb(Level, String, String, ResourceBundle, String, Object...)", "8")
  def logrb(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      bundleName: String,
      msg: String,
      params: scala.Array[AnyRef]
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setParameters(params)
    doLog(lr, bundleName)
  }

  /** Log a message, specifying source class, method, and resource bundle,
    * with an optional list of message parameters.
    */
  def logrb(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      bundle: ResourceBundle,
      msg: String,
      params: AnyRef*
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    if (params != null && params.length != 0) {
      lr.setParameters(params.toArray)
    }
    doLog(lr, bundle)
  }

  /** Log a message, specifying source class, method, and resource bundle,
    * with an optional list of message parameters (no source class/method).
    */
  def logrb(
      level: Level,
      bundle: ResourceBundle,
      msg: String,
      params: AnyRef*
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    if (params != null && params.length != 0) {
      lr.setParameters(params.toArray)
    }
    doLog(lr, bundle)
  }

  /** Log a message, specifying source class, method, and resource bundle
    * name, with associated Throwable information.
    */
  @deprecated("Use logrb(Level, String, String, ResourceBundle, String, Throwable)", "8")
  def logrb(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      bundleName: String,
      msg: String,
      thrown: Throwable
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setThrown(thrown)
    doLog(lr, bundleName)
  }

  /** Log a message, specifying source class, method, and resource bundle,
    * with associated Throwable information.
    */
  def logrb(
      level: Level,
      sourceClass: String,
      sourceMethod: String,
      bundle: ResourceBundle,
      msg: String,
      thrown: Throwable
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setThrown(thrown)
    doLog(lr, bundle)
  }

  /** Log a message, specifying resource bundle, with associated Throwable
    * information.
    */
  def logrb(
      level: Level,
      bundle: ResourceBundle,
      msg: String,
      thrown: Throwable
  ): Unit = {
    if (!isLoggable(level)) {
      return
    }
    val lr = new LogRecord(level, msg)
    lr.setThrown(thrown)
    doLog(lr, bundle)
  }

  // ---------------------------------------------------------------------
  // Start of convenience methods for logging method entries and returns.
  // ---------------------------------------------------------------------

  /** Log a method entry: a LogRecord with message "ENTRY", level FINER. */
  def entering(sourceClass: String, sourceMethod: String): Unit = {
    logp(Level.FINER, sourceClass, sourceMethod, "ENTRY")
  }

  /** Log a method entry, with one parameter: "ENTRY {0}", level FINER. */
  def entering(sourceClass: String, sourceMethod: String, param1: AnyRef): Unit = {
    logp(
      Level.FINER,
      sourceClass,
      sourceMethod,
      "ENTRY {0}",
      scala.Array[AnyRef](param1)
    )
  }

  /** Log a method entry, with an array of parameters: "ENTRY" followed by a
    * format {N} indicator for each entry in the parameter array, level FINER.
    */
  def entering(
      sourceClass: String,
      sourceMethod: String,
      params: scala.Array[AnyRef]
  ): Unit = {
    var msg = "ENTRY"
    if (params == null) {
      logp(Level.FINER, sourceClass, sourceMethod, msg)
      return
    }
    if (!isLoggable(Level.FINER)) return
    if (params.length > 0) {
      val b = new java.lang.StringBuilder(msg)
      var i = 0
      while (i < params.length) {
        b.append(' ').append('{').append(i).append('}')
        i += 1
      }
      msg = b.toString()
    }
    logp(Level.FINER, sourceClass, sourceMethod, msg, params)
  }

  /** Log a method return: a LogRecord with message "RETURN", level FINER. */
  def exiting(sourceClass: String, sourceMethod: String): Unit = {
    logp(Level.FINER, sourceClass, sourceMethod, "RETURN")
  }

  /** Log a method return, with result object: "RETURN {0}", level FINER. */
  def exiting(sourceClass: String, sourceMethod: String, result: AnyRef): Unit = {
    logp(Level.FINER, sourceClass, sourceMethod, "RETURN {0}", result)
  }

  /** Log throwing an exception: a LogRecord with message "THROW", level
    * FINER, and the Throwable.
    */
  def throwing(sourceClass: String, sourceMethod: String, thrown: Throwable): Unit = {
    if (!isLoggable(Level.FINER)) {
      return
    }
    val lr = new LogRecord(Level.FINER, "THROW")
    lr.setSourceClassName(sourceClass)
    lr.setSourceMethodName(sourceMethod)
    lr.setThrown(thrown)
    doLog(lr)
  }

  // =======================================================================
  // Start of simple convenience methods using level names as method names
  // =======================================================================

  /** Log a SEVERE message. */
  def severe(msg: String): Unit = log(Level.SEVERE, msg)

  /** Log a WARNING message. */
  def warning(msg: String): Unit = log(Level.WARNING, msg)

  /** Log an INFO message. */
  def info(msg: String): Unit = log(Level.INFO, msg)

  /** Log a CONFIG message. */
  def config(msg: String): Unit = log(Level.CONFIG, msg)

  /** Log a FINE message. */
  def fine(msg: String): Unit = log(Level.FINE, msg)

  /** Log a FINER message. */
  def finer(msg: String): Unit = log(Level.FINER, msg)

  /** Log a FINEST message. */
  def finest(msg: String): Unit = log(Level.FINEST, msg)

  /** Log a SEVERE message, constructed only if it will be logged. */
  def severe(msgSupplier: Supplier[String]): Unit =
    log(Level.SEVERE, msgSupplier)

  /** Log a WARNING message, constructed only if it will be logged. */
  def warning(msgSupplier: Supplier[String]): Unit =
    log(Level.WARNING, msgSupplier)

  /** Log an INFO message, constructed only if it will be logged. */
  def info(msgSupplier: Supplier[String]): Unit = log(Level.INFO, msgSupplier)

  /** Log a CONFIG message, constructed only if it will be logged. */
  def config(msgSupplier: Supplier[String]): Unit =
    log(Level.CONFIG, msgSupplier)

  /** Log a FINE message, constructed only if it will be logged. */
  def fine(msgSupplier: Supplier[String]): Unit = log(Level.FINE, msgSupplier)

  /** Log a FINER message, constructed only if it will be logged. */
  def finer(msgSupplier: Supplier[String]): Unit =
    log(Level.FINER, msgSupplier)

  /** Log a FINEST message, constructed only if it will be logged. */
  def finest(msgSupplier: Supplier[String]): Unit =
    log(Level.FINEST, msgSupplier)

  // ================================================================
  // End of convenience methods
  // ================================================================

  /** Set the log level specifying which message levels will be logged by
    * this logger. If the new level is null, this Logger inherits its level
    * from its nearest ancestor with a specific (non-null) level value.
    */
  @throws[SecurityException]
  def setLevel(newLevel: Level): Unit = {
    checkPermission()
    Logger.treeLock.synchronized {
      levelObject = newLevel
      updateEffectiveLevel()
    }
  }

  private[logging] final def isLevelInitialized(): Boolean =
    levelObject != null

  /** Get the log Level that has been specified for this Logger (may be null).
    */
  def getLevel(): Level = levelObject

  /** Check if a message of the given level would actually be logged by this
    * logger, based on the logger's effective level.
    */
  def isLoggable(level: Level): Boolean = {
    val lv = levelValue
    if (level.intValue() < lv || lv == Logger.offValue) {
      return false
    }
    true
  }

  /** Get the name for this logger (null for anonymous Loggers). */
  def getName(): String = name

  /** Add a log Handler to receive logging messages.
    * @throws NullPointerException
    *   if handler is null
    */
  @throws[SecurityException]
  def addHandler(handler: Handler): Unit = {
    java.util.Objects.requireNonNull(handler)
    checkPermission()
    handlers.add(handler)
    ()
  }

  /** Remove a log Handler. Returns silently if the given Handler is not found
    * or is null.
    */
  @throws[SecurityException]
  def removeHandler(handler: Handler): Unit = {
    checkPermission()
    if (handler == null) {
      return
    }
    handlers.remove(handler)
    ()
  }

  /** Get the Handlers associated with this logger. */
  def getHandlers(): scala.Array[Handler] = accessCheckedHandlers()

  // This method should ideally be marked final - but unfortunately
  // it needs to be overridden by LogManager.RootLogger
  private[logging] def accessCheckedHandlers(): scala.Array[Handler] =
    handlers.toArray(Logger.emptyHandlers)

  /** Specify whether or not this logger should send its output to its parent
    * Logger.
    */
  @throws[SecurityException]
  def setUseParentHandlers(useParentHandlers: Boolean): Unit = {
    checkPermission()
    this.useParentHandlers = useParentHandlers
  }

  /** Discover whether or not this logger is sending its output to its parent
    * logger.
    */
  def getUseParentHandlers(): Boolean = useParentHandlers

  /** Sets a resource bundle on this logger.
    * @throws NullPointerException
    *   if the given bundle is null
    * @throws IllegalArgumentException
    *   if the given bundle doesn't have a base name, or if this logger already
    *   has a resource bundle set but the given bundle has a different base name
    */
  def setResourceBundle(bundle: ResourceBundle): Unit = {
    checkPermission()

    // Will throw NPE if bundle is null.
    val baseName = bundle.getBaseBundleName()

    // bundle must have a name
    if (baseName == null || baseName.isEmpty()) {
      throw new IllegalArgumentException("resource bundle must have a name")
    }

    synchronized {
      val canReplaceResourceBundle =
        catalogName == null || catalogName == baseName

      if (!canReplaceResourceBundle) {
        throw new IllegalArgumentException("can't replace resource bundle")
      }

      catalogName = baseName
      catalog = bundle
    }
  }

  /** Retrieve the localization resource bundle for this logger (may be
    * null).
    */
  def getResourceBundle(): ResourceBundle = {
    val rb = catalog
    if (rb != null) rb
    else if (catalogName != null) findResourceBundle(catalogName)
    else null
  }

  /** Retrieve the localization resource bundle name for this logger (may be
    * null).
    */
  def getResourceBundleName(): String = catalogName

  /** Return the parent for this Logger: the nearest extant ancestor. The root
    * Logger's parent is null.
    */
  def getParent(): Logger = parent

  /** Set the parent for a Logger. This method is used by the LogManager to
    * update a Logger when the namespace changes. It should not be called from
    * application code.
    * @throws NullPointerException
    *   if parent is null
    */
  @throws[SecurityException]
  def setParent(parent: Logger): Unit = {
    if (parent == null) {
      throw new NullPointerException()
    }
    checkPermission()
    doSetParent(parent)
  }

  // Private method to do the work for parenting a child
  // Logger onto a parent logger.
  private[logging] def doSetParent(newParent: Logger): Unit = {
    // It is possible this method could be called during logging, so
    // we lock the whole tree.
    Logger.treeLock.synchronized {
      // Remove ourself from any previous parent.
      if (parent != null) {
        val siblings = parent.kids
        if (siblings != null) {
          siblings.remove(this)
        }
      }

      // Set our new parent.
      parent = newParent
      if (parent.kids == null) {
        parent.kids = new java.util.ArrayList[Logger](2)
      }
      parent.kids.add(this)

      // As a result of the reparenting, the effective level
      // may have changed for us and our children.
      updateEffectiveLevel()
    }
  }

  // Recalculate the effective level for this node and
  // recursively for our children.
  private def updateEffectiveLevel(): Unit = {
    // assert Thread.holdsLock(treeLock);

    // Figure out our current effective level.
    var newLevelValue = 0
    val lo = levelObject
    if (lo != null) {
      newLevelValue = lo.intValue()
    } else {
      if (parent != null) {
        newLevelValue = parent.levelValue
      } else {
        // This may happen during initialization.
        newLevelValue = Level.INFO.intValue()
      }
    }

    // If our effective value hasn't changed, we're done.
    if (levelValue == newLevelValue) {
      return
    }

    levelValue = newLevelValue

    // Recursively update the level on each of our kids.
    if (kids != null) {
      var i = 0
      while (i < kids.size()) {
        kids.get(i).updateEffectiveLevel()
        i += 1
      }
    }
  }

  // The JDK checks LoggingPermission("control") here; Scala Native has no
  // SecurityManager.
  private def checkPermission(): Unit = ()

  // Load (or fail to load) a named resource bundle.
  private def findResourceBundle(name: String): ResourceBundle = {
    if (name == null) return null
    try {
      ResourceBundles.getBundle(name, Locale.getDefault())
    } catch {
      case _: MissingResourceException => null
    }
  }

  // Private utility method to initialize our one entry
  // resource bundle name cache and the catalog.
  // Note: for consistency reasons, we are careful to check
  // that a suitable ResourceBundle exists before setting the
  // resourceBundleName field.
  private[logging] def setupResourceInfo(name: String): Unit = synchronized {
    if (name == null) {
      return
    }

    if (catalogName != null) {
      if (catalogName == name) {
        // Nothing to do
        return
      }
      // We already have a different resource bundle name
      throw new IllegalArgumentException(
        catalogName + " != " + name
      )
    }

    val rb =
      try ResourceBundles.getBundle(name, Locale.getDefault())
      catch { case _: MissingResourceException => null }
    if (rb == null) {
      // We've failed to find an expected ResourceBundle.
      throw new MissingResourceException(
        "Can't find " + name + " bundle from ",
        name,
        ""
      )
    }
    catalogName = name
    catalog = rb
  }
}

object Logger {

  /** GLOBAL_LOGGER_NAME is a name for the global logger. */
  final val GLOBAL_LOGGER_NAME = "global"

  private[logging] val treeLock = new Object()
  private val offValue = Level.OFF.intValue()
  private val emptyHandlers = new scala.Array[Handler](0)

  /** Return global logger object with the name Logger.GLOBAL_LOGGER_NAME. */
  def getGlobal(): Logger = LogManager.getLogManager().globalLogger

  /** The "global" Logger object. */
  @deprecated("Use getGlobal()", "1.6")
  lazy val global: Logger = getGlobal()

  /** Find or create a logger for a named subsystem. If a logger has already
    * been created with the given name it is returned. Otherwise a new logger
    * is created, registered in the LogManager global namespace and configured
    * from the LogManager properties.
    *
    * @throws NullPointerException
    *   if the name is null.
    */
  def getLogger(name: String): Logger = {
    LogManager.getLogManager().demandLogger(name, null)
  }

  /** Find or create a logger for a named subsystem, with a localization
    * resource bundle.
    *
    * @throws MissingResourceException
    *   if the resourceBundleName is non-null and no corresponding resource can
    *   be found.
    * @throws IllegalArgumentException
    *   if the Logger already exists and uses a different resource bundle name
    * @throws NullPointerException
    *   if the name is null.
    */
  def getLogger(name: String, resourceBundleName: String): Logger = {
    val result =
      LogManager.getLogManager().demandLogger(name, resourceBundleName)

    // MissingResourceException or IllegalArgumentException can be
    // thrown by setupResourceInfo().
    result.setupResourceInfo(resourceBundleName)
    result
  }

  /** Create an anonymous Logger. The newly created Logger is not registered
    * in the LogManager namespace. Its parent is the root logger.
    */
  def getAnonymousLogger(): Logger = getAnonymousLogger(null)

  /** Create an anonymous Logger with a localization resource bundle. */
  def getAnonymousLogger(resourceBundleName: String): Logger = {
    val manager = LogManager.getLogManager()
    val result = new Logger(null, resourceBundleName, manager, false)
    result.anonymous = true
    val root = manager.getLogger("")
    result.doSetParent(root)
    result
  }
}
