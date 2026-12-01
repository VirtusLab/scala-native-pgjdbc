/*
 * Copyright 2025 Lorenzo Gabriele
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

/*
 * Modified by VirtusLab in 2026. The changes are Copyright (c) 2026 VirtusLab,
 * SPDX-License-Identifier: Apache-2.0.
 */

package java.sql

import java.io.PrintWriter
import java.util.concurrent.CopyOnWriteArrayList
import java.util.stream.Stream
import java.{util => ju}

/** The basic service for managing a set of JDBC drivers.
  *
  * Follows the JDK class it shadows: drivers live in a copy-on-write list (a
  * driver registering while `getConnection` iterates does not disturb the
  * iteration), "No suitable driver" errors carry SQLState 08001, and the log
  * writer receives the same trace lines. There are no class loaders or
  * SecurityManager on Scala Native, so the caller-visibility checks of the JDK
  * are not applicable.
  */
object DriverManager {
  // NOTE: `registeredDrivers` is deliberately initialized to an empty list
  // BEFORE we iterate the ServiceLoader. On Scala Native, service-loaded Driver
  // classes often run `DriverManager.registerDriver(new Driver)` from their own
  // static initializer — that call re-enters this module mid-init. If the field
  // were assigned from the ServiceLoader result it would still be null when the
  // re-entrant `registerDriver` fires, producing a NullPointerException.
  //
  // The JDK only iterates the ServiceLoader to load the driver classes; each
  // driver registers itself from its static initializer. Drivers here may not
  // (sqlite/duckdb don't), so the provider instance is registered, unless
  // instantiating it already registered a driver of the same class
  // (org.postgresql.Driver does): registering both would list the driver twice,
  // make getConnection try it twice and leave it registered after
  // Driver.deregister().
  private val registeredDrivers: CopyOnWriteArrayList[Driver] =
    new CopyOnWriteArrayList[Driver]()
  locally {
    val it = ju.ServiceLoader.load(classOf[Driver]).iterator()
    while (it.hasNext()) {
      val d = it.next()
      var present = false
      val existing = registeredDrivers.iterator()
      while (!present && existing.hasNext()) {
        present = existing.next().getClass() eq d.getClass()
      }
      if (!present) registeredDrivers.addIfAbsent(d)
    }
  }

  // The DriverAction each driver was registered with (registerDriver(Driver, DriverAction)), run on deregistration.
  private val driverActions: ju.concurrent.ConcurrentHashMap[Driver, DriverAction] =
    new ju.concurrent.ConcurrentHashMap[Driver, DriverAction]()

  @volatile private var loginTimeout: Int = 0
  @volatile private var logWriter: PrintWriter | Null = null
  @volatile private var logStream: java.io.PrintStream | Null = null

  /** Retrieves the log writer.
    */
  def getLogWriter(): PrintWriter | Null = logWriter

  /** Sets the logging/tracing PrintWriter object that is used by the
    * DriverManager and all drivers. A null argument disables logging.
    */
  def setLogWriter(out: PrintWriter | Null): Unit = {
    logStream = null
    logWriter = out
  }

  /** Sets the logging/tracing PrintStream; a null argument disables logging.
    *
    * @deprecated
    *   use `setLogWriter`
    */
  @deprecated("use setLogWriter", "JDK 1.2")
  def setLogStream(out: java.io.PrintStream | Null): Unit = {
    logStream = out
    logWriter = if (out != null) new PrintWriter(out) else null
  }

  /** Retrieves the logging/tracing PrintStream set by `setLogStream`.
    *
    * @deprecated
    *   use `getLogWriter`
    */
  @deprecated("use getLogWriter", "JDK 1.2")
  def getLogStream(): java.io.PrintStream | Null = logStream

  /** Prints a message to the current JDBC log stream.
    */
  def println(message: String): Unit = {
    val w = logWriter
    if (w != null) {
      w.println(message)
      // automatic flushing is never enabled, so we must do it ourselves
      w.flush()
    }
  }

  /** Sets the maximum time in seconds that a driver will wait while attempting
    * to connect to a database once the driver has been identified.
    */
  def setLoginTimeout(seconds: Int): Unit = {
    loginTimeout = seconds
  }

  /** Gets the maximum time in seconds that a driver can wait when attempting to
    * log in to a database.
    */
  def getLoginTimeout(): Int = loginTimeout

  /** Registers the given driver with the DriverManager.
    *
    * @throws NullPointerException
    *   if `driver` is null
    */
  @throws[SQLException]
  def registerDriver(driver: Driver): Unit = registerDriver(driver, null)

  /** Registers the given driver with the DriverManager; `da` (may be null) runs when the driver is deregistered. A
    * driver that is already registered keeps its first registration.
    *
    * @throws NullPointerException
    *   if `driver` is null
    */
  @throws[SQLException]
  def registerDriver(driver: Driver, da: DriverAction | Null): Unit = {
    if (driver != null) {
      if (registeredDrivers.addIfAbsent(driver) && da != null) {
        driverActions.put(driver, da)
      }
    } else {
      // This is for compatibility with the original DriverManager
      throw new NullPointerException()
    }
    println("registerDriver: " + driver)
  }

  /** Removes the specified driver from the DriverManager's list of registered
    * drivers. A null driver is ignored.
    */
  @throws[SQLException]
  def deregisterDriver(driver: Driver): Unit = {
    if (driver == null) {
      return
    }
    println("DriverManager.deregisterDriver: " + driver)
    if (registeredDrivers.contains(driver)) {
      val da = driverActions.remove(driver)
      if (da != null) {
        da.deregister()
      }
    }
    if (!registeredDrivers.remove(driver)) {
      // If the driver is not found, the JDK just logs it
      println("    couldn't find driver to unload")
    }
  }

  /** Attempts to locate a driver that understands the given URL.
    */
  @throws[SQLException]
  def getDriver(url: String): Driver = {
    println("DriverManager.getDriver(\"" + url + "\")")
    val it = registeredDrivers.iterator()
    while (it.hasNext()) {
      val driver = it.next()
      try {
        if (driver.acceptsURL(url)) {
          // Success!
          println("getDriver returning " + driver.getClass().getName())
          return driver
        }
      } catch {
        case _: SQLException =>
        // Drop through and try the next driver.
      }
    }
    println("getDriver: no suitable driver")
    throw new SQLException("No suitable driver", "08001")
  }

  /** Attempts to establish a connection to the given database URL.
    */
  @throws[SQLException]
  def getConnection(url: String): Connection = {
    getConnection(url, new ju.Properties())
  }

  /** Attempts to establish a connection to the given database URL with the
    * given user and password.
    */
  @throws[SQLException]
  def getConnection(url: String, user: String | Null, password: String | Null): Connection = {
    val info = new ju.Properties()
    if (user != null) info.put("user", user)
    if (password != null) info.put("password", password)
    getConnection(url, info)
  }

  /** Attempts to establish a connection to the given database URL with the
    * given properties.
    */
  @throws[SQLException]
  def getConnection(url: String, info: ju.Properties | Null): Connection = {
    if (url == null) {
      throw new SQLException("The url cannot be null", "08001")
    }
    println("DriverManager.getConnection(\"" + url + "\")")

    // Remember the first exception that gets raised so we can reraise it.
    var reason: SQLException | Null = null

    val it = registeredDrivers.iterator()
    while (it.hasNext()) {
      val aDriver = it.next()
      try {
        println("    trying " + aDriver.getClass().getName())
        val con = aDriver.connect(url, info)
        if (con != null) {
          // Success!
          println("getConnection returning " + aDriver.getClass().getName())
          return con
        }
      } catch {
        case ex: SQLException =>
          if (reason == null) {
            reason = ex
          }
      }
    }

    // if we got here nobody could connect.
    val r = reason
    if (r != null) {
      println("getConnection failed: " + r)
      throw r
    }

    println("getConnection: no suitable driver found for " + url)
    throw new SQLException("No suitable driver found for " + url, "08001")
  }

  /** Retrieves an Enumeration with all of the currently loaded JDBC drivers.
    */
  def getDrivers(): ju.Enumeration[Driver] =
    ju.Collections.enumeration(new ju.ArrayList[Driver](registeredDrivers))

  /** Retrieves a Stream with all of the currently loaded JDBC drivers.
    *
    * @since 9
    */
  def drivers(): Stream[Driver] =
    new ju.ArrayList[Driver](registeredDrivers).stream()
}
