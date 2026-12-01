/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql

import org.postgresql.jdbc.{PgConnection, ResourceLock}
import org.postgresql.jdbcurlresolver.{PgPassParser, PgServiceConfParser}
import org.postgresql.util.{
  DriverInfo,
  GT,
  HostSpec,
  PGPropertyUtil,
  PSQLException,
  PSQLState,
  SharedTimer,
  URLCoder
}
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.{IOException, InputStream}
import java.net.URL
import java.sql.{
  Connection,
  DriverManager,
  DriverPropertyInfo,
  SQLException,
  SQLFeatureNotSupportedException
}
import java.util.{ArrayList, Collections, Enumeration, Properties}
import java.util.concurrent.TimeUnit
import java.util.concurrent.locks.Condition
import java.util.logging.{Level, Logger}

import scala.util.boundary
import scala.util.boundary.break

/** The Java SQL framework allows for multiple database drivers. Each driver
  * should supply a class that implements the Driver interface
  *
  * <p>The DriverManager will try to load as many drivers as it can find and
  * then for any given connection request, it will ask each driver in turn to
  * try to connect to the target URL.</p>
  *
  * <p>It is strongly recommended that each Driver class should be small and
  * standalone so that the Driver class can be loaded and queried without
  * bringing in vast quantities of supporting code.</p>
  *
  * <p>When a Driver class is loaded, it should create an instance of itself and
  * register it with the DriverManager. This means that a user can load and
  * register a driver by doing Class.forName("foo.bah.Driver")</p>
  *
  * @see
  *   org.postgresql.PGConnection
  * @see
  *   java.sql.Driver
  */
class Driver extends java.sql.Driver {
  import Driver.*

  // Scala Native: Java runs Driver's static initializer (which registers the driver) before the
  // first instance is created; a Scala companion object is initialized only when referenced. A
  // ServiceLoader that instantiates the class must still trigger the registration, so the
  // constructor references the companion.
  Driver.ensureInitialized()

  // Helper to retrieve default properties from classloader resource
  // properties files.
  private var defaultProperties: Properties | Null = null

  private val lock: ResourceLock = new ResourceLock()

  @throws[IOException]
  private def getDefaultProperties(): Properties = {
    val ignore = lock.obtain()
    try {
      val existing = defaultProperties
      if (existing != null) {
        existing
      } else {
        // Make sure we load properties with the maximum possible privileges.
        // Scala Native: java.security.PrivilegedExceptionAction/PrivilegedActionException do not
        // exist, and doPrivileged always takes pgjdbc's "AccessController not found" path (it runs
        // the action directly), so the original `catch (PrivilegedActionException e)` branch can
        // never be reached and is not representable; the generic Throwable branch is kept as is.
        try {
          defaultProperties = doPrivileged(() => loadDefaultProperties())
        } catch {
          case e: Throwable =>
            e match {
              case io: IOException      => throw io
              case re: RuntimeException => throw re
              case er: Error            => throw er
              case _                    => throw new RuntimeException(e)
            }
        }

        defaultProperties.asInstanceOf[Properties]
      }
    } finally {
      ignore.close()
    }
  }

  @throws[IOException]
  private def loadDefaultProperties(): Properties = boundary {
    val merged = new Properties()

    try {
      PGProperty.USER.set(merged, System.getProperty("user.name"))
    } catch {
      case se: SecurityException =>
      // We're just trying to set a default, so if we can't
      // it's not a big deal.
    }

    // If we are loaded by the bootstrap classloader, getClassLoader()
    // may return null. In that case, try to fall back to the system
    // classloader.
    //
    // We should not need to catch SecurityException here as we are
    // accessing either our own classloader, or the system classloader
    // when our classloader is null. The ClassLoader javadoc claims
    // neither case can throw SecurityException.
    var cl: ClassLoader | Null = getClass().getClassLoader()
    if (cl == null) {
      LOGGER.log(
        Level.FINE,
        "Can't find our classloader for the Driver; " +
          "attempt to use the system class loader"
      )
      cl = ClassLoader.getSystemClassLoader()
    }

    if (cl == null) {
      LOGGER.log(
        Level.WARNING,
        "Can't find a classloader for the Driver; not loading driver " +
          "configuration from org/postgresql/driverconfig.properties"
      )
      break(merged) // Give up on finding defaults.
    }

    LOGGER.log(
      Level.FINE,
      "Loading driver configuration via classloader {0}",
      cl
    )

    // When loading the driver config files we don't want settings found
    // in later files in the classpath to override settings specified in
    // earlier files. To do this we've got to read the returned
    // Enumeration into temporary storage.
    val urls = new ArrayList[URL]()
    val urlEnum = getResources(
      cl.asInstanceOf[ClassLoader],
      "org/postgresql/driverconfig.properties"
    )
    while (urlEnum.hasMoreElements()) {
      urls.add(urlEnum.nextElement())
    }

    var i = urls.size() - 1
    while (i >= 0) {
      val url = urls.get(i)
      LOGGER.log(Level.FINE, "Loading driver configuration from: {0}", url)
      val is: InputStream = url.openStream()
      merged.load(is)
      is.close()
      i -= 1
    }

    merged
  }

  /** Try to make a database connection to the given URL. The driver should
    * return "null" if it realizes it is the wrong kind of driver to connect to
    * the given URL. This will be common, as when the JDBC driverManager is
    * asked to connect to a given URL, it passes the URL to each loaded driver
    * in turn.
    *
    * <p>The driver should raise an SQLException if it is the right driver to
    * connect to the given URL, but has trouble connecting to the database.</p>
    *
    * <p>The java.util.Properties argument can be used to pass arbitrary string
    * tag/value pairs as connection arguments.</p>
    *
    * <ul> <li>user - (required) The user to connect as</li> <li>password -
    * (optional) The password for the user</li> <li>ssl -(optional) Use SSL when
    * connecting to the server</li> <li>readOnly - (optional) Set connection to
    * read-only by default</li> <li>charSet - (optional) The character set to be
    * used for converting to/from the database to unicode. If multibyte is
    * enabled on the server then the character set of the database is used as
    * the default, otherwise the jvm character encoding is used as the default.
    * This value is only used when connecting to a 7.2 or older server.</li>
    * <li>loglevel - (optional) Enable logging of messages from the driver. The
    * value is an integer from 0 to 2 where: OFF = 0, INFO =1, DEBUG = 2 The
    * output is sent to DriverManager.getPrintWriter() if set, otherwise it is
    * sent to System.out.</li> <li>compatible - (optional) This is used to
    * toggle between different functionality as it changes across different
    * releases of the jdbc driver code. The values here are versions of the jdbc
    * client and not server versions. For example in 7.1 get/setBytes worked on
    * LargeObject values, in 7.2 these methods were changed to work on bytea
    * values. This change in functionality could be disabled by setting the
    * compatible level to be "7.1", in which case the driver will revert to the
    * 7.1 functionality.</li> </ul>
    *
    * <p>Normally, at least "user" and "password" properties should be included
    * in the properties. For a list of supported character encoding , see
    * http://java.sun.com/products/jdk/1.2/docs/guide/internat/encoding.doc.html
    * Note that you will probably want to have set up the Postgres database
    * itself to use the same encoding, with the {@code -E <encoding>} argument
    * to createdb.</p>
    *
    * <p>Our protocol takes the forms:</p>
    *
    * <pre> jdbc:postgresql://host:port/database?param1=val1&amp;... </pre>
    *
    * @param url
    *   the URL of the database to connect to
    * @param info
    *   a list of arbitrary tag/value pairs as connection arguments
    * @return
    *   a connection to the URL or null if it isnt us
    * @exception
    *   SQLException if a database access error occurs or the url is
    *   {@code null}
    * @see
    *   java.sql.Driver#connect
    */
  @throws[SQLException]
  override def connect(url: String, info: Properties | Null): Connection | Null =
    boundary {
      if (url == null) {
        throw new SQLException("url is null")
      }
      // get defaults
      if (!url.startsWith("jdbc:postgresql:")) {
        break(null)
      }
      val defaults: Properties =
        try {
          getDefaultProperties()
        } catch {
          case ioe: IOException =>
            throw new PSQLException(
              GT.tr(
                "Error loading default settings from driverconfig.properties"
              ),
              PSQLState.UNEXPECTED_ERROR,
              ioe
            )
        }

      // override defaults with provided properties
      var props: Properties | Null = new Properties(defaults)
      if (info != null) {
        val e = info.stringPropertyNames()
        val it = e.iterator()
        while (it.hasNext()) {
          val propName = it.next()
          val propValue = info.getProperty(propName)
          if (propValue == null) {
            throw new PSQLException(
              GT.tr(
                "Properties for the driver contains a non-string value for the key "
              )
                + propName,
              PSQLState.UNEXPECTED_ERROR
            )
          }
          props.asInstanceOf[Properties].setProperty(propName, propValue)
        }
      }
      // parse URL and add more properties
      props = parseURL(url, props)
      if (props == null) {
        throw new PSQLException(
          GT.tr("Unable to parse URL {0}", url),
          PSQLState.UNEXPECTED_ERROR
        )
      }
      val parsedProps = props.asInstanceOf[Properties]
      try {

        LOGGER.log(Level.FINE, "Connecting with URL: {0}", url)

        // Enforce login timeout, if specified, by running the connection
        // attempt in a separate thread. If we hit the timeout without the
        // connection completing, we abandon the connection attempt in
        // the calling thread, but the separate thread will keep trying.
        // Eventually, the separate thread will either fail or complete
        // the connection; at that point we clean up the connection if
        // we managed to establish one after all. See ConnectThread for
        // more details.
        val timeout = Driver.timeout(parsedProps)
        // (no break here: boundary.Break is an Exception and the catch below would swallow it)
        if (timeout <= 0) {
          makeConnection(url, parsedProps)
        } else {
          val ct = new ConnectThread(url, parsedProps)
          val thread = new Thread(ct, "PostgreSQL JDBC driver connection thread")
          thread.setDaemon(true) // Don't prevent the VM from shutting down
          thread.start()
          ct.getResult(timeout)
        }
      } catch {
        case ex1: PSQLException =>
          LOGGER.log(Level.FINE, "Connection error: ", ex1)
          // re-throw the exception, otherwise it will be caught next, and a
          // org.postgresql.unusual error will be returned instead.
          throw ex1
        case ex2: Exception =>
          if (
            "java.security.AccessControlException" == ex2.getClass().getName()
          ) {
            // java.security.AccessControlException has been deprecated for removal, so compare the class name
            throw new PSQLException(
              GT.tr(
                "Your security policy has prevented the connection from being attempted.  You probably need to grant the connect java.net.SocketPermission to the database server host and port that you wish to connect to."
              ),
              PSQLState.UNEXPECTED_ERROR,
              ex2
            )
          }
          LOGGER.log(Level.FINE, "Unexpected connection error: ", ex2)
          throw new PSQLException(
            GT.tr(
              "Something unusual has occurred to cause the driver to fail. Please report this exception."
            ),
            PSQLState.UNEXPECTED_ERROR,
            ex2
          )
      }
    }

  /** this is an empty method left here for graalvm we removed the ability to
    * setup the logger from properties due to a security issue
    * @param props
    *   Connection Properties
    */
  @annotation.nowarn("msg=unused")
  private def setupLoggerFromProperties(props: Properties): Unit = {}

  /** Returns true if the driver thinks it can open a connection to the given
    * URL. Typically, drivers will return true if they understand the
    * subprotocol specified in the URL and false if they don't. Our protocols
    * start with jdbc:postgresql:
    *
    * @param url
    *   the URL of the driver
    * @return
    *   true if this driver accepts the given URL
    * @see
    *   java.sql.Driver#acceptsURL
    */
  override def acceptsURL(url: String): Boolean =
    parseURL(url, null) != null

  /** The getPropertyInfo method is intended to allow a generic GUI tool to
    * discover what properties it should prompt a human for in order to get
    * enough information to connect to a database.
    *
    * <p>Note that depending on the values the human has supplied so far,
    * additional values may become necessary, so it may be necessary to iterate
    * through several calls to getPropertyInfo</p>
    *
    * @param url
    *   the Url of the database to connect to
    * @param info
    *   a proposed list of tag/value pairs that will be sent on connect open.
    * @return
    *   An array of DriverPropertyInfo objects describing possible properties.
    *   This array may be an empty array if no properties are required
    * @see
    *   java.sql.Driver#getPropertyInfo
    */
  override def getPropertyInfo(
      url: String,
      info: Properties
  ): Array[DriverPropertyInfo] = {
    var copy = new Properties(info)
    val parse = parseURL(url, copy)
    if (parse != null) {
      copy = parse
    }

    val knownProperties = PGProperty.values
    val props = new Array[DriverPropertyInfo](knownProperties.length)
    var i = 0
    while (i < props.length) {
      props(i) = knownProperties(i).toDriverPropertyInfo(copy)
      i += 1
    }

    props
  }

  override def getMajorVersion(): Int =
    DriverInfo.MAJOR_VERSION

  override def getMinorVersion(): Int =
    DriverInfo.MINOR_VERSION

  /** Report whether the driver is a genuine JDBC compliant driver. A driver may
    * only report "true" here if it passes the JDBC compliance tests, otherwise
    * it is required to return false. JDBC compliance requires full support for
    * the JDBC API and full support for SQL 92 Entry Level.
    *
    * <p>For PostgreSQL, this is not yet possible, as we are not SQL92 compliant
    * (yet).</p>
    */
  override def jdbcCompliant(): Boolean = false

  override def getParentLogger(): Logger = PARENT_LOGGER
}

object Driver {

  /** Scala Native: forces this object's initializer (see the class constructor). */
  private[postgresql] def ensureInitialized(): Unit = ()

  private var registeredDriver: Driver | Null = null
  private val PARENT_LOGGER: Logger = Logger.getLogger("org.postgresql")
  private val LOGGER: Logger = Logger.getLogger("org.postgresql.Driver")
  private val SHARED_TIMER: SharedTimer = new SharedTimer()

  try {
    // moved the registerDriver from the constructor to here
    // because some clients call the driver themselves (I know, as
    // my early jdbc work did - and that was based on other examples).
    // Placing it here, means that the driver is registered once only.
    register()
  } catch {
    case e: SQLException =>
      throw new ExceptionInInitializerError(e)
  }

  // Scala Native: java.lang.reflect.Method/Class.forName and java.security.AccessController do not
  // exist. pgjdbc looks up AccessController reflectively and, when the class is not found (as on
  // JDK versions where it was removed), runs the action directly; that is the only reachable path.
  @throws[Throwable]
  private def doPrivileged[T](action: () => T): T =
    action()

  // Scala Native: there are no classpath resources and java.lang.ClassLoader has no getResources,
  // so the lookup of org/postgresql/driverconfig.properties always finds no resources.
  @annotation.nowarn("msg=unused")
  private def getResources(cl: ClassLoader, name: String): Enumeration[URL] =
    Collections.emptyEnumeration[URL]()

  /** Perform a connect in a separate thread; supports getting the results from
    * the original thread while enforcing a login timeout.
    */
  private class ConnectThread(
      private val url: String,
      private val props: Properties
  ) extends Runnable {
    private val lock: ResourceLock = new ResourceLock()
    private val lockCondition: Condition = lock.newCondition()

    private var result: Connection | Null = null
    private var resultException: Throwable | Null = null
    private var abandoned: Boolean = false

    override def run(): Unit = {
      var conn: Connection | Null = null
      var error: Throwable | Null = null

      try {
        conn = makeConnection(url, props)
        error = null
      } catch {
        case t: Throwable =>
          conn = null
          error = t
      }

      val ignore = lock.obtain()
      try {
        if (abandoned) {
          if (conn != null) {
            try {
              conn.close()
            } catch {
              case ignored: SQLException =>
              // TODO: should we rethrow it?
            }
          }
        } else {
          result = conn
          resultException = error
          lockCondition.signal()
        }
      } finally {
        ignore.close()
      }
    }

    /** Get the connection result from this (assumed running) thread. If the
      * timeout is reached without a result being available, a SQLException is
      * thrown.
      *
      * @param timeout
      *   timeout in milliseconds
      * @return
      *   the new connection, if successful
      * @throws SQLException
      *   if a connection error occurs or the timeout is reached
      */
    @throws[SQLException]
    def getResult(timeout: Long): Connection = {
      val expiry = TimeUnit.NANOSECONDS.toMillis(System.nanoTime()) + timeout
      val ignore = lock.obtain()
      try {
        boundary[Connection] {
          while (true) {
            val r = result
            if (r != null) {
              break(r)
            }

            val resultException = this.resultException
            if (resultException != null) {
              resultException match {
                case sqle: SQLException =>
                  sqle.fillInStackTrace()
                  throw sqle
                case _ =>
                  throw new PSQLException(
                    GT.tr(
                      "Something unusual has occurred to cause the driver to fail. Please report this exception."
                    ),
                    PSQLState.UNEXPECTED_ERROR,
                    resultException
                  )
              }
            }

            val delay =
              expiry - TimeUnit.NANOSECONDS.toMillis(System.nanoTime())
            if (delay <= 0) {
              abandoned = true
              throw new PSQLException(
                GT.tr("Connection attempt timed out."),
                PSQLState.CONNECTION_UNABLE_TO_CONNECT
              )
            }

            try {
              lockCondition.await(delay, TimeUnit.MILLISECONDS)
            } catch {
              case ie: InterruptedException =>
                // reset the interrupt flag
                Thread.currentThread().interrupt()
                abandoned = true

                // throw an unchecked exception which will hopefully not be ignored by the calling code
                throw new RuntimeException(
                  GT.tr("Interrupted while attempting to connect.")
                )
            }
          }
          throw new IllegalStateException() // unreachable: the loop above only exits via break/throw
        }
      } finally {
        ignore.close()
      }
    }
  }

  /** Create a connection from URL and properties. Always does the connection
    * work in the current thread without enforcing a timeout, regardless of any
    * timeout specified in the properties.
    *
    * @param url
    *   the original URL
    * @param props
    *   the parsed/defaulted connection properties
    * @return
    *   a new connection
    * @throws SQLException
    *   if the connection could not be made
    */
  @throws[SQLException]
  private def makeConnection(url: String, props: Properties): Connection =
    new PgConnection(hostSpecs(props), props, url)

  /** Returns the server version series of this driver and the specific build
    * number.
    *
    * @return
    *   JDBC driver version
    * @deprecated
    *   use {@link #getMajorVersion()} and {@link #getMinorVersion()} instead
    */
  @deprecated("use getMajorVersion() and getMinorVersion() instead", "")
  def getVersion(): String =
    DriverInfo.DRIVER_FULL_NAME

  /** Constructs a new DriverURL, splitting the specified URL into its component
    * parts.
    *
    * @param url
    *   JDBC URL to parse
    * @param defaults
    *   Default properties
    * @return
    *   Properties with elements added from the url
    */
  def parseURL(url: String, defaults: Properties | Null): Properties | Null =
    boundary {
      // priority 1 - URL values
      val priority1Url = new Properties()
      // priority 2 - Properties given as argument to DriverManager.getConnection()
      // argument "defaults" EXCLUDING defaults
      // priority 3 - Values retrieved by "service"
      val priority3Service = new Properties()
      // priority 4 - Properties loaded by Driver.loadDefaultProperties() (user, org/postgresql/driverconfig.properties)
      // argument "defaults" INCLUDING defaults
      // priority 5 - PGProperty defaults for PGHOST, PGPORT, PGDBNAME

      var urlServer = url
      var urlArgs = ""

      val qPos = url.indexOf('?')
      if (qPos != -1) {
        urlServer = url.substring(0, qPos)
        urlArgs = url.substring(qPos + 1)
      }

      if (!urlServer.startsWith("jdbc:postgresql:")) {
        LOGGER.log(
          Level.FINE,
          "JDBC URL must start with \"jdbc:postgresql:\" but was: {0}",
          url
        )
        break(null)
      }
      urlServer = urlServer.substring("jdbc:postgresql:".length())

      if ("//" == urlServer || "///" == urlServer) {
        urlServer = ""
      } else if (urlServer.startsWith("//")) {
        urlServer = urlServer.substring(2)
        val slashCount = urlServer.chars().filter(ch => ch == '/').count()
        if (slashCount > 1) {
          LOGGER.log(
            Level.WARNING,
            "JDBC URL contains too many / characters: {0}",
            url
          )
          break(null)
        }
        val slash = urlServer.indexOf('/')
        if (slash == -1) {
          LOGGER.log(
            Level.WARNING,
            "JDBC URL must contain a / at the end of the host or port: {0}",
            url
          )
          break(null)
        }
        if (!urlServer.endsWith("/")) {
          val value = urlDecode(urlServer.substring(slash + 1))
          if (value == null) {
            break(null)
          }
          PGProperty.PG_DBNAME.set(priority1Url, value)
        }
        urlServer = urlServer.substring(0, slash)

        val addresses = urlServer.split(",")
        val hosts = new java.lang.StringBuilder()
        val ports = new java.lang.StringBuilder()
        for (address <- addresses) {
          val portIdx = address.lastIndexOf(':')
          if (portIdx != -1 && address.lastIndexOf(']') < portIdx) {
            val portStr = address.substring(portIdx + 1)
            ports.append(portStr)
            val hostStr: CharSequence = address.subSequence(0, portIdx)
            if (hostStr.length() == 0) {
              hosts.append(PGProperty.PG_HOST.getDefaultValue())
            } else {
              hosts.append(hostStr)
            }
          } else {
            ports.append(PGProperty.PG_PORT.getDefaultValue())
            hosts.append(address)
          }
          ports.append(',')
          hosts.append(',')
        }
        ports.setLength(ports.length() - 1)
        hosts.setLength(hosts.length() - 1)
        PGProperty.PG_HOST.set(priority1Url, hosts.toString())
        PGProperty.PG_PORT.set(priority1Url, ports.toString())
      } else if (urlServer.startsWith("/")) {
        break(null)
      } else {
        val value = urlDecode(urlServer)
        if (value == null) {
          break(null)
        }
        priority1Url.setProperty(PGProperty.PG_DBNAME.getName(), value)
      }

      // parse the args part of the url
      val args = urlArgs.split("&")
      var serviceName: String | Null = null
      // Scala Native: an index loop, not `for (token <- args)`: the `return null` inside it, as a break in the
      // closure, throws boundary.Break, and a throw on Native runs the system unwinder
      // (docs/benchmark-results/2026-11-21-cpu.md).
      var argIdx = 0
      while (argIdx < args.length) {
        val token = args(argIdx)
        if (!token.isEmpty()) {
          val pos = token.indexOf('=')
          if (pos == -1) {
            priority1Url.setProperty(token, "")
          } else {
            val pName = PGPropertyUtil.translatePGServiceToPGProperty(
              token.substring(0, pos)
            )
            val pValue = urlDecode(token.substring(pos + 1))
            if (pValue == null) {
              break(null)
            }
            if (PGProperty.SERVICE.getName() == pName) {
              serviceName = pValue
            } else {
              priority1Url.setProperty(pName, pValue)
            }
          }
        }
        argIdx += 1
      }

      // load pg_service.conf
      if (serviceName != null) {
        LOGGER.log(Level.FINE, "Processing option [?service={0}]", serviceName)
        val result = PgServiceConfParser.getServiceProperties(serviceName)
        if (result == null) {
          LOGGER.log(
            Level.WARNING,
            "Definition of service [{0}] not found",
            serviceName
          )
          break(null)
        }
        priority3Service.putAll(result)
      }

      // combine result based on order of priority
      val result = new Properties()
      result.putAll(priority1Url)
      if (defaults != null) {
        // priority 2 - forEach() returns all entries EXCEPT defaults
        defaults.forEach((k, v) => result.putIfAbsent(k, v))
      }
      priority3Service.forEach((k, v) => result.putIfAbsent(k, v))
      if (defaults != null) {
        // priority 4 - stringPropertyNames() returns all entries INCLUDING defaults
        defaults
          .stringPropertyNames()
          .forEach(s =>
            result.putIfAbsent(s, castNonNull(defaults.getProperty(s)))
          )
      }
      // priority 5 - PGProperty defaults for PGHOST, PGPORT, PGDBNAME
      result.putIfAbsent(
        PGProperty.PG_PORT.getName(),
        castNonNull(PGProperty.PG_PORT.getDefaultValue())
      )
      result.putIfAbsent(
        PGProperty.PG_HOST.getName(),
        castNonNull(PGProperty.PG_HOST.getDefaultValue())
      )
      if (PGProperty.USER.getOrDefault(result) != null) {
        result.putIfAbsent(
          PGProperty.PG_DBNAME.getName(),
          castNonNull(PGProperty.USER.getOrDefault(result))
        )
      }

      // consistency check
      if (!PGPropertyUtil.propertiesConsistencyCheck(result)) {
        break(null)
      }

      // try to load .pgpass if password is missing
      if (PGProperty.PASSWORD.getOrDefault(result) == null) {
        val password = PgPassParser.getPassword(
          PGProperty.PG_HOST.getOrDefault(result),
          PGProperty.PG_PORT.getOrDefault(result),
          PGProperty.PG_DBNAME.getOrDefault(result),
          PGProperty.USER.getOrDefault(result)
        )
        if (password != null && !password.isEmpty()) {
          PGProperty.PASSWORD.set(result, password)
        }
      }
      //
      result
    }

  // decode url, on failure log and return null
  private def urlDecode(url: String): String | Null = {
    try {
      URLCoder.decode(url)
    } catch {
      case e: IllegalArgumentException =>
        LOGGER.log(
          Level.FINE,
          "Url [{0}] parsing failed with error [{1}]",
          Array[AnyRef](url, e.getMessage())
        )
        null
    }
  }

  /** @return
    *   the address portion of the URL
    */
  private def hostSpecs(props: Properties): Array[HostSpec] = {
    val hosts = castNonNull(PGProperty.PG_HOST.getOrDefault(props)).split(",")
    val ports = castNonNull(PGProperty.PG_PORT.getOrDefault(props)).split(",")
    val localSocketAddress = PGProperty.LOCAL_SOCKET_ADDRESS.getOrDefault(props)
    val hostSpecs = new Array[HostSpec](hosts.length)
    var i = 0
    while (i < hostSpecs.length) {
      hostSpecs(i) =
        new HostSpec(hosts(i), Integer.parseInt(ports(i)), localSocketAddress)
      i += 1
    }
    hostSpecs
  }

  /** @return
    *   the timeout from the URL, in milliseconds
    */
  private def timeout(props: Properties): Long = {
    val timeout = PGProperty.LOGIN_TIMEOUT.getOrDefault(props)
    // Scala Native: the `return` inside try becomes a flag tested after it. A break inside `try` throws
    // boundary.Break, and on Native a throw runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    var parsed = 0L
    var isParsed = false
    if (timeout != null) {
      try {
        parsed = (java.lang.Float.parseFloat(timeout) * 1000).toLong
        isParsed = true
      } catch {
        case e: NumberFormatException =>
          LOGGER.log(
            Level.WARNING,
            "Couldn't parse loginTimeout value: {0}",
            timeout
          )
      }
    }
    if (isParsed) parsed else DriverManager.getLoginTimeout().toLong * 1000
  }

  /** This method was added in v6.5, and simply throws an SQLException for an
    * unimplemented method. I decided to do it this way while implementing the
    * JDBC2 extensions to JDBC, as it should help keep the overall driver size
    * down. It now requires the call Class and the function name to help when
    * the driver is used with closed software that don't report the stack trace
    *
    * @param callClass
    *   the call Class
    * @param functionName
    *   the name of the unimplemented function with the type of its arguments
    * @return
    *   PSQLException with a localized message giving the complete description
    *   of the unimplemented function
    */
  def notImplemented(
      callClass: Class[?],
      functionName: String
  ): SQLFeatureNotSupportedException =
    new SQLFeatureNotSupportedException(
      GT.tr(
        "Method {0} is not yet implemented.",
        callClass.getName() + "." + functionName
      ),
      PSQLState.NOT_IMPLEMENTED.getState()
    )

  def getSharedTimer(): SharedTimer = SHARED_TIMER

  /** Register the driver against {@link DriverManager}. This is done
    * automatically when the class is loaded. Dropping the driver from
    * DriverManager's list is possible using {@link #deregister()} method.
    *
    * @throws IllegalStateException
    *   if the driver is already registered
    * @throws SQLException
    *   if registering the driver fails
    */
  @throws[SQLException]
  def register(): Unit = {
    if (isRegistered()) {
      throw new IllegalStateException(
        "Driver is already registered. It can only be registered once."
      )
    }
    val registeredDriver = new Driver()
    DriverManager.registerDriver(registeredDriver)
    Driver.registeredDriver = registeredDriver
  }

  /** According to JDBC specification, this driver is registered against
    * {@link DriverManager} when the class is loaded. To avoid leaks, this
    * method allow unregistering the driver so that the class can be gc'ed if
    * necessary.
    *
    * @throws IllegalStateException
    *   if the driver is not registered
    * @throws SQLException
    *   if deregistering the driver fails
    */
  @throws[SQLException]
  def deregister(): Unit = {
    val d = registeredDriver
    if (d == null) {
      throw new IllegalStateException(
        "Driver is not registered (or it has not been registered using Driver.register() method)"
      )
    }
    DriverManager.deregisterDriver(d)
    registeredDriver = null
  }

  /** @return
    *   {@code true} if the driver is registered against {@link DriverManager}
    */
  def isRegistered(): Boolean = registeredDriver != null
}
