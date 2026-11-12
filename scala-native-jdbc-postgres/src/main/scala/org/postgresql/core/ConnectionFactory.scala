/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core

import org.postgresql.PGProperty
import org.postgresql.core.v3.ConnectionFactoryImpl
import org.postgresql.util.{GT, HostSpec, PSQLException, PSQLState}

import java.io.IOException
import java.sql.SQLException
import java.util.Properties
import java.util.logging.{Level, Logger}

/** Handles protocol-specific connection setup.
  */
abstract class ConnectionFactory {

  @throws[SQLException]
  def openConnectionImpl(
      hostSpecs: Array[HostSpec],
      info: Properties
  ): QueryExecutor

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
    */
  @throws[SQLException]
  def openConnection(
      hostSpecs: Array[HostSpec],
      info: Properties
  ): QueryExecutor = {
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
        return queryExecutor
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
