/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.util

import org.postgresql.PGProperty

import java.util.{Locale, Properties}
import java.util.logging.{Level, Logger}

import scala.util.boundary
import scala.util.boundary.break

/** routines to support PG properties
  */
class PGPropertyUtil

object PGPropertyUtil {

  private val LOGGER: Logger =
    Logger.getLogger(classOf[PGPropertyUtil].getName())

  /** converts PGPORT String to Integer
    *
    * @param portStr
    *   value of port
    * @return
    *   value of port or null
    */
  private def convertPgPortToInt(portStr: String): Integer | Null = {
    try {
      val port = Integer.parseInt(portStr)
      if (port < 1 || port > 65535) {
        LOGGER.log(
          Level.WARNING,
          "JDBC URL port: {0} not valid (1:65535) ",
          portStr
        )
        null
      } else {
        Integer.valueOf(port)
      }
    } catch {
      case _: NumberFormatException =>
        LOGGER.log(Level.WARNING, "JDBC URL invalid port number: {0}", portStr)
        null
    }
  }

  /** Validate properties. Goal is to detect inconsistencies and report
    * understandable messages
    *
    * @param properties
    *   properties
    * @return
    *   false if errors found
    */
  def propertiesConsistencyCheck(properties: Properties): Boolean = boundary {
    //
    val hosts = PGProperty.PG_HOST.getOrDefault(properties)
    if (hosts == null) {
      LOGGER.log(
        Level.WARNING,
        "Property [{0}] can not be null",
        PGProperty.PG_HOST.getName()
      )
      break(false)
    }
    val ports = PGProperty.PG_PORT.getOrDefault(properties)
    if (ports == null) {
      LOGGER.log(
        Level.WARNING,
        "Property [{0}] can not be null",
        PGProperty.PG_PORT.getName()
      )
      break(false)
    }

    // check port values
    // Scala Native: an index loop, not `for (portStr <- ...)`: a break inside the closure throws boundary.Break,
    // and a throw on Native runs the system unwinder (docs/benchmark-results/2026-11-21-cpu.md).
    val portStrs = ports.split(",")
    var portIdx = 0
    while (portIdx < portStrs.length) {
      if (PGPropertyUtil.convertPgPortToInt(portStrs(portIdx)) == null) {
        break(false)
      }
      portIdx += 1
    }

    // check count of hosts and count of ports
    val hostCount = hosts.split(",").length
    val portCount = ports.split(",").length
    if (hostCount != portCount) {
      LOGGER.log(
        Level.WARNING,
        "Properties [{0}] [{1}] must have same amount of values",
        Array[AnyRef](
          PGProperty.PG_HOST.getName(),
          PGProperty.PG_PORT.getName()
        )
      )
      LOGGER.log(
        Level.WARNING,
        "Property [{0}] ; value [{1}] ; count [{2}]",
        Array[AnyRef](
          PGProperty.PG_HOST.getName(),
          hosts,
          Integer.valueOf(hostCount)
        )
      )
      LOGGER.log(
        Level.WARNING,
        "Property [{0}] ; value [{1}] ; count [{2}]",
        Array[AnyRef](
          PGProperty.PG_PORT.getName(),
          ports,
          Integer.valueOf(portCount)
        )
      )
      break(false)
    }
    //
    true
  }

  /** translate PGSERVICEFILE keys host, port, dbname Example: "host" becomes
    * "PGHOST"
    *
    * @param serviceKey
    *   key in pg_service.conf
    * @return
    *   translated property or the same value if translation is not needed
    */
  // translate PGSERVICEFILE keys host, port, dbname
  def translatePGServiceToPGProperty(serviceKey: String): String = {
    val testKey = "PG" + serviceKey.toUpperCase(Locale.ROOT)
    if (
      PGProperty.PG_HOST.getName().equals(testKey)
      || PGProperty.PG_PORT.getName().equals(testKey)
      || PGProperty.PG_DBNAME.getName().equals(testKey)
    ) {
      testKey
    } else {
      serviceKey
    }
  }

  /** translate PGSERVICEFILE keys host, port, dbname Example: "PGHOST" becomes
    * "host"
    *
    * @param propertyKey
    *   postgres property
    * @return
    *   translated property or the same value if translation is not needed
    */
  def translatePGPropertyToPGService(propertyKey: String): String = {
    if (
      PGProperty.PG_HOST.getName().equals(propertyKey)
      || PGProperty.PG_PORT.getName().equals(propertyKey)
      || PGProperty.PG_DBNAME.getName().equals(propertyKey)
    ) {
      propertyKey.substring(2).toLowerCase(Locale.ROOT)
    } else {
      propertyKey
    }
  }
}
