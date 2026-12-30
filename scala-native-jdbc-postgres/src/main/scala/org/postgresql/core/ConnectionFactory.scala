/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.PGProperty
import org.postgresql.core.v3.ConnectionFactoryImpl
import org.postgresql.util.{GT, HostSpec, PSQLException, PSQLState}

import java.io.IOException
import java.sql.SQLException
import java.util.Properties
import java.util.logging.{Level, Logger}

import scala.util.boundary
import scala.util.boundary.break

/** Handles protocol-specific connection setup.
  */
abstract class ConnectionFactory {

  /** Implementation of {@link #openConnection} for a particular protocol
    * version. Implemented by subclasses of {@link ConnectionFactory}.
    *
    * @param hostSpecs
    *   at least one host and port to connect to; multiple elements for
    *   round-robin failover
    * @param info
    *   extra properties controlling the connection; notably, "password" if
    *   present supplies the password to authenticate with.
    * @return
    *   the new, initialized, connection, or <code>null</code> if this protocol
    *   version is not supported by the server.
    * @throws SQLException
    *   if the connection could not be established for a reason other than
    *   protocol version incompatibility.
    */
  @throws[SQLException]
  def openConnectionImpl(
      hostSpecs: Array[HostSpec],
      info: Properties
  ): QueryExecutor

  /** Safely close the given stream.
    *
    * @param newStream
    *   The stream to close.
    */
  protected def closeStream(newStream: PGStream | Null): Unit = {
    if (newStream != null) {
      try {
        newStream.close()
      } catch {
        case e: IOException =>
          ConnectionFactory.LOGGER.log(
            Level.WARNING,
            "Failed to closed stream with error: {0}",
            e
          )
      }
    }
  }
}

object ConnectionFactory {
  private val LOGGER = Logger.getLogger(classOf[ConnectionFactory].getName)

  /** Establishes and initializes a new connection.
    *
    * <p>If the "protocolVersion" property is specified, only that protocol
    * version is tried. Otherwise, all protocols are tried in order, falling
    * back to older protocols as necessary.</p>
    *
    * <p>Currently, protocol versions 3 (7.4+) is supported.</p>
    *
    * @param hostSpecs
    *   at least one host and port to connect to; multiple elements for
    *   round-robin failover
    * @param info
    *   extra properties controlling the connection; notably, "password" if
    *   present supplies the password to authenticate with.
    * @return
    *   the new, initialized, connection
    * @throws SQLException
    *   if the connection could not be established.
    */
  @throws[SQLException]
  def openConnection(
      hostSpecs: Array[HostSpec],
      info: Properties
  ): QueryExecutor = boundary {
    val protoName = PGProperty.PROTOCOL_VERSION.getOrDefault(info)

    if (
      protoName != null && !protoName.isEmpty()
      && (protoName.equalsIgnoreCase("3")
        || protoName.equalsIgnoreCase("3.0")
        || protoName.equalsIgnoreCase("3.2"))
    ) {
      val connectionFactory = new ConnectionFactoryImpl()
      val queryExecutor = connectionFactory.openConnectionImpl(hostSpecs, info)
      if (queryExecutor != null) {
        break(queryExecutor)
      }
    }

    throw new PSQLException(
      GT.tr(
        "A connection could not be made using the requested protocol {0}.",
        protoName
      ),
      PSQLState.CONNECTION_UNABLE_TO_CONNECT
    )
  }
}
