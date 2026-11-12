package java.sql

import scala.collection.mutable
import scala.util.Try

import scala.jdk.CollectionConverters.*
import scala.util.control.NonFatal
import java.{util => ju}

/** The basic service for managing a set of JDBC drivers.
  */
object DriverManager {
  // NOTE: `drivers` is deliberately initialized to an empty buffer BEFORE we
  // iterate the ServiceLoader. On Scala Native, service-loaded Driver classes
  // often run `DriverManager.registerDriver(new Driver)` from their own static
  // initializer — that call re-enters this module mid-init. If we used
  // `ArrayBuffer.from(serviceLoader)` the field would still be null when the
  // re-entrant `registerDriver` fires, producing a NullPointerException.
  private val drivers: mutable.ArrayBuffer[Driver] = mutable.ArrayBuffer.empty
  locally {
    val it = ju.ServiceLoader.load(classOf[Driver]).iterator().asScala
    while (it.hasNext) {
      val d = it.next()
      if (!drivers.contains(d)) drivers.append(d)
    }
  }

  /** Registers the given driver with the DriverManager.
    */
  def registerDriver(driver: Driver): Unit = {
    if (!drivers.contains(driver)) {
      drivers.append(driver)
    }
  }

  /** Removes the specified driver from the DriverManager's list of registered
    * drivers.
    */
  def deregisterDriver(driver: Driver): Unit = {
    drivers.filterInPlace(_ != driver)
  }

  /** Attempts to establish a connection to the given database URL.
    */
  def getConnection(url: String): Connection = {
    getConnection(url, null, null)
  }

  /** Attempts to establish a connection to the given database URL with the
    * given properties.
    */
  def getConnection(url: String, info: java.util.Properties): Connection = {
    var lastError: SQLException | Null = null
    val it = drivers.iterator
    while (it.hasNext) {
      val driver = it.next()
      try {
        val c = driver.connect(url, info)
        if (c != null) return c.nn
      } catch {
        case e: SQLException => lastError = e
      }
    }
    val err = lastError
    if (err != null) throw err.nn
    else throw new SQLException(s"No suitable driver found for $url")
  }

  /** Attempts to establish a connection to the given database URL with the
    * given user and password.
    */
  def getConnection(url: String, user: String, password: String): Connection = {
    val properties = new java.util.Properties()
    if (user != null) properties.setProperty("user", user)
    if (password != null) properties.setProperty("password", password)
    getConnection(url, properties)
  }

  /** Retrieves an Enumeration of all of the currently loaded JDBC drivers.
    */
  def getDrivers(): ju.Enumeration[Driver] =
    drivers.iterator.asJavaEnumeration
}
