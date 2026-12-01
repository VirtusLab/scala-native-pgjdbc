/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package java.util.logging

import java.io.{FileInputStream, IOException, InputStream, StringReader}
import java.util.Properties

/** Scala Native port of `java.util.logging.LogManager`.
  *
  * There is a single global LogManager object that is used to maintain a set
  * of shared state about Loggers and log services: the hierarchical namespace
  * of named Loggers and the logging configuration properties.
  *
  * At startup the configuration is read from the file named by the
  * `java.util.logging.config.file` system property if set, and otherwise from
  * a built-in copy of the JDK's default `conf/logging.properties` (root level
  * INFO, root handler a ConsoleHandler at INFO with a SimpleFormatter).
  *
  * Configuration properties honoured, as in the JDK:
  *   - `handlers` (root logger handlers, installed lazily on first use)
  *   - `<logger>.level`, `<logger>.handlers`, `<logger>.useParentHandlers`
  *   - `<handler-class>.level` / `.formatter` / `.encoding` / `.filter`
  *   - `java.util.logging.SimpleFormatter.format`
  *
  * Scala Native cannot instantiate arbitrary classes by name, so handler,
  * formatter and filter class names are resolved against the classes this
  * package provides (`java.util.logging.ConsoleHandler`,
  * `java.util.logging.SimpleFormatter`); other names are reported the way the
  * JDK reports a class that cannot be loaded.
  */
class LogManager protected () {

  // The global LogManager object's properties.
  @volatile private var props: Properties = new Properties()

  // Table of named Loggers that maps names to Loggers, guarded by `this`.
  private val namedLoggers = new java.util.HashMap[String, Logger]()

  @volatile private[logging] var rootLogger: Logger = null
  @volatile private[logging] var globalLogger: Logger = null

  // Have we done the primordial reading of the configuration file?
  // (Must be done after a suitable amount of java.lang.System
  // initialization has been done)
  @volatile private var readPrimordialConfiguration = false

  // Global handlers state (JDK: globalHandlersState)
  @volatile private var globalHandlersState: Int = LogManager.STATE_INITIALIZED

  private val listeners =
    new java.util.concurrent.CopyOnWriteArrayList[Runnable]()

  private val defaultLevel = Level.INFO

  // ---------------------------------------------------------------------
  // initialization
  // ---------------------------------------------------------------------

  // JDK: ensureLogManagerInitialized
  private def initialize(): Unit = {
    // Read configuration.
    readPrimordialConfigurationOnce()

    // Create and retain Logger for the root of the namespace.
    val root = new LogManager.RootLogger(this)
    rootLogger = root
    addLogger(root)
    if (!root.isLevelInitialized()) {
      root.setLevel(defaultLevel)
    }

    // Adding the global Logger.
    val global = new Logger(Logger.GLOBAL_LOGGER_NAME, null, this, true)
    globalLogger = global
    addLogger(global)

    // Add a shutdown hook to close the global handlers, like the JDK's
    // Cleaner thread.
    try {
      Runtime
        .getRuntime()
        .addShutdownHook(new Thread(() => {
          this.synchronized {
            globalHandlersState = LogManager.STATE_SHUTDOWN
          }
          reset()
        }))
    } catch {
      case _: IllegalStateException => // shutdown already in progress
      case _: Exception             =>
    }
  }

  private def readPrimordialConfigurationOnce(): Unit = {
    if (!readPrimordialConfiguration) {
      // If System.in/out/err are null, it's a good
      // indication that we're still in the
      // bootstrapping phase
      if (System.out == null) {
        return
      }
      readPrimordialConfiguration = true
      try {
        readConfiguration()
      } catch {
        case _: Exception =>
        // JDK: `assert false : "Exception raised while reading logging
        // configuration: " + ex;` -- swallowed when assertions are disabled
        // (the default).
      }
    }
  }

  /** Adds a configuration listener to be invoked each time the logging
    * configuration is read.
    * @throws NullPointerException
    *   if the listener is null.
    */
  def addConfigurationListener(listener: Runnable): LogManager = {
    val r = java.util.Objects.requireNonNull(listener)
    checkPermission()
    listeners.add(r)
    this
  }

  /** Removes a previously registered configuration listener.
    * @throws NullPointerException
    *   if the listener is null.
    */
  def removeConfigurationListener(listener: Runnable): Unit = {
    val key = java.util.Objects.requireNonNull(listener)
    checkPermission()
    listeners.remove(key)
    ()
  }

  // ---------------------------------------------------------------------
  // logger registry
  // ---------------------------------------------------------------------

  // If logger.getUseParentHandlers() returns 'true' and any of the logger's
  // parents have levels or handlers defined, make sure they are instantiated.
  private def processParentHandlers(logger: Logger, name: String): Unit = {
    val useParent = getBooleanProperty(name + ".useParentHandlers", true)
    if (!useParent) {
      logger.setUseParentHandlers(false)
    }

    var ix = 1
    var more = true
    while (more) {
      val ix2 = name.indexOf('.', ix)
      if (ix2 < 0) {
        more = false
      } else {
        val pname = name.substring(0, ix2)
        if (
          getProperty(pname + ".level") != null ||
          getProperty(pname + ".handlers") != null
        ) {
          // This pname has a level/handlers definition.
          // Make sure it exists.
          demandLogger(pname, null)
        }
        ix = ix2 + 1
      }
    }
  }

  // Find or create a specified logger instance (JDK: demandLogger).
  private[logging] def demandLogger(
      name: String,
      resourceBundleName: String
  ): Logger = {
    if (name == null) throw new NullPointerException()
    var result = getLogger(name)
    if (result == null) {
      // only allocate the new logger once
      val newLogger = new Logger(name, resourceBundleName, this, false)
      while (result == null) {
        if (addLogger(newLogger)) {
          // We successfully added the new Logger that we
          // created above so return it without refetching.
          return newLogger
        }

        // We didn't add the new Logger that we created above
        // because another thread added a Logger with the same
        // name after our null check above and before our call
        // to addLogger(). We have to refetch the Logger because
        // addLogger() returns a boolean instead of the Logger
        // reference itself.
        result = getLogger(name)
      }
    }
    result
  }

  /** Add a named logger. This does nothing and returns false if a logger with
    * the same name is already registered.
    *
    * The Logger factory methods call this method to register each newly
    * created Logger. The logger's level is set from the `<name>.level`
    * property (if present), its parent is set to the nearest existing
    * ancestor, and existing descendants are re-parented onto it.
    *
    * @return
    *   true if the argument logger was registered successfully, false if a
    *   logger of that name already exists.
    * @throws NullPointerException
    *   if the logger name is null.
    */
  def addLogger(logger: Logger): Boolean = {
    val name = logger.getName()
    if (name == null) {
      throw new NullPointerException()
    }
    this.synchronized {
      if (namedLoggers.containsKey(name)) {
        // We already have a registered logger with the given name.
        return false
      }
      namedLoggers.put(name, logger)
    }

    // Apply any initial level defined for the new logger, unless
    // the logger's level is already initialized
    val level = getLevelProperty(name + ".level", null)
    if (level != null && !logger.isLevelInitialized()) {
      logger.setLevel(level)
    }

    // instantiation of the handler is done in the LogManager.addLogger
    // implementation as a handler class may be only visible to LogManager
    // subclass for the custom log manager case
    if (name.nonEmpty) {
      loadLoggerHandlers(logger, name, name + ".handlers")
    }

    processParentHandlers(logger, name)

    // Find the new node and its parent.
    Logger.treeLock.synchronized {
      if (name.nonEmpty) {
        // Walk up the tree for the nearest existing ancestor.
        var parent: Logger = null
        var pname = name
        while (parent == null && pname.nonEmpty) {
          val ix = pname.lastIndexOf('.')
          pname = if (ix < 0) "" else pname.substring(0, ix)
          parent = getLogger(pname)
        }
        // (no parent only while the root logger is being created)
        if (parent != null) {
          logger.doSetParent(parent)
        }
      }

      // Walk over the children and tell them we are their new parent.
      val prefix = if (name.isEmpty) "" else name + "."
      val snapshot = this.synchronized {
        new java.util.ArrayList[Logger](namedLoggers.values())
      }
      var i = 0
      while (i < snapshot.size()) {
        val child = snapshot.get(i)
        val cname = child.getName()
        if (
          (child ne logger) && cname.length() > name.length() &&
          cname.startsWith(prefix)
        ) {
          val cp = child.getParent()
          // re-parent if our new logger is a nearer ancestor
          if (
            cp == null || cp.getName() == null ||
            cp.getName().length() < name.length()
          ) {
            child.doSetParent(logger)
          }
        }
        i += 1
      }
    }
    true
  }

  /** Method to find a named logger. Returns null if no logger of that name
    * has been registered.
    */
  def getLogger(name: String): Logger = this.synchronized {
    namedLoggers.get(name)
  }

  /** Get an enumeration of known logger names. */
  def getLoggerNames(): java.util.Enumeration[String] = this.synchronized {
    java.util.Collections.enumeration(
      new java.util.ArrayList[String](namedLoggers.keySet())
    )
  }

  private def allLoggers(): java.util.ArrayList[Logger] = this.synchronized {
    new java.util.ArrayList[Logger](namedLoggers.values())
  }

  // ---------------------------------------------------------------------
  // configuration
  // ---------------------------------------------------------------------

  /** Reads and initializes the logging configuration.
    *
    * If the "java.util.logging.config.class" system property is set, the JDK
    * instantiates that class; Scala Native cannot, so this is reported to
    * System.err and the file based configuration is used, as the JDK does
    * when the class fails. If "java.util.logging.config.file" is set the
    * properties are read from that file, otherwise the built-in default
    * configuration is used.
    */
  @throws[IOException]
  @throws[SecurityException]
  def readConfiguration(): Unit = {
    checkPermission()

    // if a configuration class is specified, load it and use it.
    val cname = System.getProperty("java.util.logging.config.class")
    if (cname != null) {
      // JDK: instantiate the class, which is assumed to configure logging.
      // Not possible on Scala Native: report and drop through.
      System.err.println(
        "Logging configuration class \"" + cname + "\" failed"
      )
      System.err.println(
        "java.lang.ClassNotFoundException: " + cname +
          " (class instantiation by name is not supported on Scala Native)"
      )
    }

    val fname = System.getProperty("java.util.logging.config.file")
    if (fname != null) {
      val in = new FileInputStream(fname)
      try {
        readConfiguration(in)
      } finally {
        in.close()
      }
    } else {
      readDefaultConfiguration()
    }
  }

  // JDK: reads ${java.home}/conf/logging.properties
  private def readDefaultConfiguration(): Unit = {
    checkPermission()
    reset()
    this.synchronized {
      globalHandlersState = LogManager.STATE_READING_CONFIG
      try {
        val p = new Properties()
        p.load(new StringReader(LogManager.DEFAULT_CONFIG))
        props = p
      } catch {
        case t: Throwable =>
          globalHandlersState = LogManager.STATE_INITIALIZED
          throw t
      }
    }
    finishReadConfiguration()
  }

  /** Reset the logging configuration.
    *
    * For all named loggers, the reset operation removes and closes all
    * Handlers and (except for the root logger) sets the level to null. The
    * root logger's level is set to Level.INFO.
    */
  @throws[SecurityException]
  def reset(): Unit = {
    checkPermission()

    this.synchronized {
      props = new Properties()
      // make sure we keep original state
      // until reset is finished.
      if (globalHandlersState != LogManager.STATE_SHUTDOWN) {
        globalHandlersState = LogManager.STATE_INITIALIZED
      }
    }
    val loggers = allLoggers()
    var i = 0
    while (i < loggers.size()) {
      resetLogger(loggers.get(i))
      i += 1
    }
  }

  // Private method to reset an individual target logger.
  private def resetLogger(logger: Logger): Unit = {
    // Close all the Logger handlers.
    val targets = logger.getHandlers()
    var i = 0
    while (i < targets.length) {
      val h = targets(i)
      logger.removeHandler(h)
      try {
        h.close()
      } catch {
        case _: Exception =>
        // Problems closing a handler?  Keep going...
      }
      i += 1
    }
    val name = logger.getName()
    if (name != null && name == "") {
      // This is the root logger.
      logger.setLevel(defaultLevel)
    } else {
      logger.setLevel(null)
    }
  }

  /** Reinitialize the logging properties and reread the logging
    * configuration from the given stream, which should be in
    * java.util.Properties format.
    *
    * Any log level definitions in the new configuration file will be applied
    * using Logger.setLevel(), if the target Logger exists.
    */
  @throws[IOException]
  @throws[SecurityException]
  def readConfiguration(ins: InputStream): Unit = {
    checkPermission()

    // Reset (and, as a side effect, flag that the global handlers need
    // to be re-initialized)
    reset()

    this.synchronized {
      globalHandlersState = LogManager.STATE_READING_CONFIG
      try {
        // Load the properties
        val p = new Properties()
        p.load(ins)
        props = p
      } catch {
        case t: Throwable =>
          globalHandlersState = LogManager.STATE_INITIALIZED
          throw t
      }
    }
    finishReadConfiguration()
  }

  private def finishReadConfiguration(): Unit = {
    this.synchronized {
      try {
        // Instantiate new configuration objects.
        val names = parseClassNames("config")
        var i = 0
        while (i < names.length) {
          val word = names(i)
          System.err.println("Can't load config class \"" + word + "\"")
          System.err.println(
            "java.lang.ClassNotFoundException: " + word +
              " (class instantiation by name is not supported on Scala Native)"
          )
          i += 1
        }

        // Set levels on any pre-existing loggers, based on the new properties.
        setLevelsOnExistingLoggers()

        // Note that we need to reinitialize global handles when
        // they are first referenced.
        globalHandlersState = LogManager.STATE_UNINITIALIZED
      } catch {
        case t: Throwable =>
          // If an error occurred, we shouldn't leave the system in
          // a weird state...
          globalHandlersState = LogManager.STATE_INITIALIZED
          throw t
      }
    }
    invokeConfigurationListeners()
  }

  private def invokeConfigurationListeners(): Unit = {
    var t: Throwable = null
    val it = listeners.iterator()
    while (it.hasNext()) {
      val c = it.next()
      try {
        c.run()
      } catch {
        case x: Throwable =>
          if (t == null) t = x else t.addSuppressed(x)
      }
    }
    // Listeners are not supposed to throw exceptions, but if that
    // happens, we will rethrow the first error or exception that is raised
    // after all listeners have been invoked.
    if (t != null) throw t
  }

  // Private method to set a level on a logger.
  // If necessary, we raise privilege before doing the call.
  private def setLevelsOnExistingLoggers(): Unit = {
    val enm = props.propertyNames()
    while (enm.hasMoreElements()) {
      val key = enm.nextElement().asInstanceOf[String]
      if (key.endsWith(".level")) {
        val ix = key.length() - 6
        val name = key.substring(0, ix)
        val level = getLevelProperty(key, null)
        if (level == null) {
          System.err.println("Bad level value for property: " + key)
        } else {
          val l = getLogger(name)
          if (l != null) {
            l.setLevel(level)
          }
        }
      }
    }
  }

  /** Get the value of a logging property. Returns null if not found. */
  def getProperty(name: String): String = props.getProperty(name)

  // Package private method to get a String property.
  // If the property is not defined we return the given default value.
  private[logging] def getStringProperty(
      name: String,
      defaultValue: String
  ): String = {
    val v = getProperty(name)
    if (v == null) defaultValue else v.trim()
  }

  // Package private method to get an integer property.
  private[logging] def getIntProperty(name: String, defaultValue: Int): Int = {
    val v = getProperty(name)
    if (v == null) return defaultValue
    try {
      Integer.parseInt(v.trim())
    } catch {
      case _: Exception => defaultValue
    }
  }

  // Package private method to get a long property.
  private[logging] def getLongProperty(name: String, defaultValue: Long): Long = {
    val v = getProperty(name)
    if (v == null) return defaultValue
    try {
      java.lang.Long.parseLong(v.trim())
    } catch {
      case _: Exception => defaultValue
    }
  }

  // Package private method to get a boolean property.
  private[logging] def getBooleanProperty(
      name: String,
      defaultValue: Boolean
  ): Boolean = {
    var v = getProperty(name)
    if (v == null) return defaultValue
    v = v.toLowerCase()
    if (v == "true" || v == "1") true
    else if (v == "false" || v == "0") false
    else defaultValue
  }

  // Package private method to get a Level property.
  private[logging] def getLevelProperty(
      name: String,
      defaultValue: Level
  ): Level = {
    val v = getProperty(name)
    if (v == null) return defaultValue
    val l = Level.findLevel(v.trim())
    if (l != null) l else defaultValue
  }

  // Package private method to get a filter property.
  // We return an instance of the class named by the "name"
  // property. If the property is not defined or has problems
  // we return the defaultValue.
  private[logging] def getFilterProperty(
      name: String,
      defaultValue: Filter
  ): Filter = {
    // No Filter implementations can be loaded by name on Scala Native;
    // the JDK silently falls back to the default when loading fails.
    defaultValue
  }

  // Package private method to get a formatter property.
  private[logging] def getFormatterProperty(
      name: String,
      defaultValue: Formatter
  ): Formatter = {
    val v = getProperty(name)
    if (v != null) {
      v.trim() match {
        case "java.util.logging.SimpleFormatter" => return new SimpleFormatter()
        case _                                   =>
        // We got one of a variety of exceptions in creating the
        // class or creating an instance.
        // Drop through.
      }
    }
    // We got an exception.  Return the defaultValue.
    defaultValue
  }

  // get a list of whitespace separated classnames from a property.
  private def parseClassNames(propertyName: String): scala.Array[String] = {
    val hands = getProperty(propertyName)
    if (hands == null) {
      return new scala.Array[String](0)
    }
    hands
      .trim()
      .split("[\\s,]+")
      .filter(_.nonEmpty)
  }

  // Load the handlers named by `handlersPropertyName` onto the logger.
  private def loadLoggerHandlers(
      logger: Logger,
      name: String,
      handlersPropertyName: String
  ): Unit = {
    val names = parseClassNames(handlersPropertyName)
    var i = 0
    while (i < names.length) {
      val type0 = names(i)
      val hdl: Handler = type0 match {
        case "java.util.logging.ConsoleHandler" => new ConsoleHandler()
        case _                                  => null
      }
      if (hdl == null) {
        System.err.println("Can't load log handler \"" + type0 + "\"")
        System.err.println(
          "java.lang.ClassNotFoundException: " + type0 +
            " (class instantiation by name is not supported on Scala Native)"
        )
      } else {
        // Check if there is a property defining the
        // this handler's level.
        val levs = getProperty(type0 + ".level")
        if (levs != null) {
          val l = Level.findLevel(levs.trim())
          if (l != null) {
            hdl.setLevel(l)
          } else {
            // Probably a bad level. Drop through.
            System.err.println("Can't set level for " + type0)
          }
        }
        // Add this Handler to the logger
        logger.addHandler(hdl)
      }
      i += 1
    }
  }

  // Private method to load the global handlers.
  // We do the real work lazily, when the global handlers
  // are first used.
  private[logging] def initializeGlobalHandlers(): Unit = {
    var state = globalHandlersState
    if (
      state == LogManager.STATE_INITIALIZED ||
      state == LogManager.STATE_SHUTDOWN
    ) {
      // Nothing to do: return.
      return
    }

    // If we have not initialized global handlers yet (or need to
    // reinitialize them), lets do it now.
    this.synchronized {
      state = globalHandlersState
      if (
        state == LogManager.STATE_INITIALIZED ||
        state == LogManager.STATE_SHUTDOWN ||
        state == LogManager.STATE_INITIALIZING ||
        state == LogManager.STATE_READING_CONFIG
      ) {
        // Nothing to do: return, or a recursive call while initializing.
        return
      }
      globalHandlersState = LogManager.STATE_INITIALIZING
      try {
        loadLoggerHandlers(rootLogger, null, "handlers")
      } finally {
        if (globalHandlersState != LogManager.STATE_SHUTDOWN) {
          globalHandlersState = LogManager.STATE_INITIALIZED
        }
      }
    }
  }

  /** Check that the current context is trusted to modify the logging
    * configuration. Scala Native has no SecurityManager, so this never
    * throws.
    */
  @throws[SecurityException]
  def checkAccess(): Unit = checkPermission()

  private def checkPermission(): Unit = ()
}

object LogManager {

  /** String value of the LoggingMXBean's ObjectName. */
  final val LOGGING_MXBEAN_NAME = "java.util.logging:type=Logging"

  // Global handlers state
  private val STATE_INITIALIZED = 0 // initial state
  private val STATE_INITIALIZING = 1
  private val STATE_READING_CONFIG = 2
  private val STATE_UNINITIALIZED = 3
  private val STATE_SHUTDOWN = 4 // terminal state

  // The JDK's default ${java.home}/conf/logging.properties
  private val DEFAULT_CONFIG: String =
    """############################################################
      |#  	Default Logging Configuration File
      |############################################################
      |
      |# "handlers" specifies a comma-separated list of log Handler
      |# classes.  These handlers will be installed during VM startup.
      |handlers= java.util.logging.ConsoleHandler
      |
      |# Default global logging level.
      |.level= INFO
      |
      |############################################################
      |# Handler specific properties.
      |############################################################
      |
      |# default file output is in user's home directory.
      |java.util.logging.FileHandler.pattern = %h/java%u.log
      |java.util.logging.FileHandler.limit = 50000
      |java.util.logging.FileHandler.count = 1
      |java.util.logging.FileHandler.maxLocks = 100
      |java.util.logging.FileHandler.formatter = java.util.logging.XMLFormatter
      |
      |# Limit the messages that are printed on the console to INFO and above.
      |java.util.logging.ConsoleHandler.level = INFO
      |java.util.logging.ConsoleHandler.formatter = java.util.logging.SimpleFormatter
      |
      |############################################################
      |# Facility-specific properties.
      |############################################################
      |
      |# For example, set the com.xyz.foo logger to only log SEVERE
      |# messages:
      |com.xyz.foo.level = SEVERE
      |""".stripMargin

  private val initLock = new Object()
  @volatile private var manager: LogManager = null
  private var underConstruction: LogManager = null

  /** Returns the global LogManager object. */
  def getLogManager(): LogManager = {
    val m = manager
    if (m != null) return m
    initLock.synchronized {
      if (manager != null) return manager
      // Recursive call from the initializing thread.
      if (underConstruction != null) return underConstruction
      val mgr = new LogManager()
      underConstruction = mgr
      try {
        mgr.initialize()
      } finally {
        manager = mgr
        underConstruction = null
      }
      mgr
    }
  }

  // We use a subclass of Logger for the root logger, so
  // that we only instantiate the global handlers when they
  // are first needed.
  private final class RootLogger(mgr: LogManager)
      extends Logger("", null, mgr, true) {

    override def log(record: LogRecord): Unit = {
      // Make sure that the global handlers have been instantiated.
      mgr.initializeGlobalHandlers()
      super.log(record)
    }

    override def addHandler(h: Handler): Unit = {
      mgr.initializeGlobalHandlers()
      super.addHandler(h)
    }

    override def removeHandler(h: Handler): Unit = {
      mgr.initializeGlobalHandlers()
      super.removeHandler(h)
    }

    override private[logging] def accessCheckedHandlers(): scala.Array[Handler] = {
      mgr.initializeGlobalHandlers()
      super.accessCheckedHandlers()
    }
  }
}
