/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql

import org.postgresql.jdbc.PgConnection
import org.postgresql.util.{GT, HostSpec, PSQLException, PSQLState, SharedTimer}

import java.sql.{DriverManager, DriverPropertyInfo, SQLException, SQLFeatureNotSupportedException}
import java.util.Properties
import java.util.logging.Logger

/** Minimal Scala Native port of
  * `vendor/pgjdbc/pgjdbc/src/main/java/org/postgresql/Driver.java`.
  *
  * Supports URLs of the form
  *   `jdbc:postgresql://[host[:port][,host[:port]]*]/database?key1=val1&key2=val2`
  *
  * Features intentionally deferred to a later wave: pg_service.conf lookup,
  * .pgpass loading, PGPropertyUtil name translation, URL percent decoding,
  * login timeout thread, default properties resource loading.
  */
object Driver {

  val PARENT_LOGGER: Logger = Logger.getLogger("org.postgresql")
  private val LOGGER: Logger = Logger.getLogger("org.postgresql.Driver")
  private val SHARED_TIMER: SharedTimer = new SharedTimer()

  def getSharedTimer(): SharedTimer = SHARED_TIMER

  @volatile private var registeredDriver: Driver | Null = null

  // Register on class load.
  try {
    register()
  } catch {
    case e: SQLException =>
      throw new ExceptionInInitializerError(e)
  }

  @throws[SQLException]
  def register(): Unit = {
    if (isRegistered()) {
      throw new IllegalStateException(
        "Driver is already registered. It can only be registered once."
      )
    }
    val d = new Driver()
    DriverManager.registerDriver(d)
    registeredDriver = d
  }

  @throws[SQLException]
  def deregister(): Unit = {
    val d = registeredDriver
    if (d == null) {
      throw new IllegalStateException(
        "Driver is not registered (or has not been registered recently)"
      )
    }
    DriverManager.deregisterDriver(d)
    registeredDriver = null
  }

  def isRegistered(): Boolean = registeredDriver != null

  /** Parse a `jdbc:postgresql:` URL and return a Properties map with PGHOST,
    * PGPORT, PGDBNAME, and any query-string parameters populated. Returns
    * `null` if the URL does not match the expected shape.
    */
  def parseURL(url: String, defaults: Properties | Null): Properties | Null = {
    val priority1Url = new Properties()

    var urlServer = url
    var urlArgs = ""
    val qPos = url.indexOf('?')
    if (qPos != -1) {
      urlServer = url.substring(0, qPos)
      urlArgs = url.substring(qPos + 1)
    }

    if (!urlServer.startsWith("jdbc:postgresql:")) return null
    urlServer = urlServer.substring("jdbc:postgresql:".length)

    if (urlServer == "//" || urlServer == "///") {
      urlServer = ""
    } else if (urlServer.startsWith("//")) {
      urlServer = urlServer.substring(2)
      val slash = urlServer.indexOf('/')
      if (slash == -1) return null
      if (!urlServer.endsWith("/")) {
        PGProperty.PG_DBNAME.set(priority1Url, urlServer.substring(slash + 1))
      }
      urlServer = urlServer.substring(0, slash)

      val addresses = urlServer.split(",")
      val hosts = new StringBuilder()
      val ports = new StringBuilder()
      var i = 0
      while (i < addresses.length) {
        val address = addresses(i)
        val portIdx = address.lastIndexOf(':')
        if (portIdx != -1 && address.lastIndexOf(']') < portIdx) {
          val portStr = address.substring(portIdx + 1)
          ports.append(portStr)
          val hostStr = address.substring(0, portIdx)
          if (hostStr.isEmpty) hosts.append(PGProperty.PG_HOST.getDefaultValue())
          else hosts.append(hostStr)
        } else {
          ports.append(PGProperty.PG_PORT.getDefaultValue())
          hosts.append(address)
        }
        ports.append(',')
        hosts.append(',')
        i += 1
      }
      ports.setLength(ports.length - 1)
      hosts.setLength(hosts.length - 1)
      PGProperty.PG_HOST.set(priority1Url, hosts.toString)
      PGProperty.PG_PORT.set(priority1Url, ports.toString)
    } else if (urlServer.startsWith("/")) {
      return null
    } else {
      priority1Url.setProperty(PGProperty.PG_DBNAME.getName(), urlServer)
    }

    // Parse query-string args.
    if (urlArgs.nonEmpty) {
      val args = urlArgs.split("&")
      var i = 0
      while (i < args.length) {
        val token = args(i)
        if (token.nonEmpty) {
          val pos = token.indexOf('=')
          if (pos == -1) {
            priority1Url.setProperty(token, "")
          } else {
            priority1Url.setProperty(token.substring(0, pos), token.substring(pos + 1))
          }
        }
        i += 1
      }
    }

    // Merge: URL values win over caller-provided defaults.
    val result = new Properties()
    val names1 = priority1Url.stringPropertyNames().iterator()
    while (names1.hasNext()) {
      val k = names1.next()
      result.setProperty(k.nn, priority1Url.getProperty(k.nn).nn)
    }
    if (defaults != null) {
      val names = defaults.nn.stringPropertyNames().iterator()
      while (names.hasNext()) {
        val k = names.next()
        if (!result.containsKey(k)) {
          result.setProperty(k.nn, defaults.nn.getProperty(k.nn).nn)
        }
      }
    }
    // Defaults for PGHOST, PGPORT.
    if (!result.containsKey(PGProperty.PG_PORT.getName())) {
      result.setProperty(PGProperty.PG_PORT.getName(), PGProperty.PG_PORT.getDefaultValue().nn)
    }
    if (!result.containsKey(PGProperty.PG_HOST.getName())) {
      result.setProperty(PGProperty.PG_HOST.getName(), PGProperty.PG_HOST.getDefaultValue().nn)
    }
    // If DBNAME missing, fall back to user.
    if (
      !result.containsKey(PGProperty.PG_DBNAME.getName()) &&
      result.containsKey("user")
    ) {
      result.setProperty(PGProperty.PG_DBNAME.getName(), result.getProperty("user").nn)
    }

    result
  }

  private def hostSpecs(props: Properties): Array[HostSpec] = {
    val hosts =
      PGProperty.PG_HOST.getOrDefault(props).nn.split(",")
    val ports =
      PGProperty.PG_PORT.getOrDefault(props).nn.split(",")
    val localSocketAddress = PGProperty.LOCAL_SOCKET_ADDRESS.getOrDefault(props)
    val result = new Array[HostSpec](hosts.length)
    var i = 0
    while (i < hosts.length) {
      result(i) = new HostSpec(hosts(i), Integer.parseInt(ports(i)), localSocketAddress)
      i += 1
    }
    result
  }

  def notImplemented(
      callClass: Class[?],
      functionName: String
  ): SQLFeatureNotSupportedException =
    new SQLFeatureNotSupportedException(
      GT.tr(
        "Method {0} is not yet implemented.",
        callClass.getName + "." + functionName
      ),
      PSQLState.NOT_IMPLEMENTED.getState()
    )
}

class Driver extends java.sql.Driver {

  @throws[SQLException]
  override def connect(
      url: String,
      info: Properties
  ): java.sql.Connection | Null = {
    if (url == null) throw new SQLException("url is null")
    if (!url.startsWith("jdbc:postgresql:")) return null

    // Merge caller-supplied info into a fresh Properties.
    val props = new Properties()
    if (info != null) {
      val it = info.nn.stringPropertyNames().iterator()
      while (it.hasNext()) {
        val k = it.next().nn
        val v = info.nn.getProperty(k)
        if (v == null) {
          throw new PSQLException(
            GT.tr("Properties for the driver contains a non-string value for the key ") + k,
            PSQLState.UNEXPECTED_ERROR
          )
        }
        props.setProperty(k, v.nn)
      }
    }

    val parsed = Driver.parseURL(url, props)
    if (parsed == null) {
      throw new PSQLException(
        GT.tr("Unable to parse URL {0}", url),
        PSQLState.UNEXPECTED_ERROR
      )
    }

    try {
      new PgConnection(Driver.hostSpecs(parsed.nn), parsed.nn, url)
    } catch {
      case ex: PSQLException => throw ex
      case ex: SQLException  => throw ex
      case ex: Exception =>
        throw new PSQLException(
          GT.tr("Something unusual has occurred to cause the driver to fail. Please report this exception."),
          PSQLState.UNEXPECTED_ERROR,
          ex
        )
    }
  }

  override def acceptsURL(url: String): Boolean =
    Driver.parseURL(url, null) != null

  override def getPropertyInfo(
      url: String,
      info: Properties
  ): Array[DriverPropertyInfo] = {
    val copy = new Properties()
    if (info != null) {
      val it = info.nn.stringPropertyNames().iterator()
      while (it.hasNext()) {
        val k = it.next().nn
        copy.setProperty(k, info.nn.getProperty(k).nn)
      }
    }
    val parsed = Driver.parseURL(url, copy)
    val src = if (parsed != null) parsed.nn else copy

    val knownProperties = PGProperty.values
    val result = new Array[DriverPropertyInfo](knownProperties.length)
    var i = 0
    while (i < knownProperties.length) {
      val p = knownProperties(i)
      val dpi = new DriverPropertyInfo(p.getName(), p.getOrDefault(src))
      dpi.required = false
      dpi.description = ""
      result(i) = dpi
      i += 1
    }
    result
  }

  override def getMajorVersion(): Int =
    org.postgresql.util.DriverInfo.MAJOR_VERSION

  override def getMinorVersion(): Int =
    org.postgresql.util.DriverInfo.MINOR_VERSION

  override def jdbcCompliant(): Boolean = false

  override def getParentLogger(): java.util.logging.Logger = Driver.PARENT_LOGGER
}
