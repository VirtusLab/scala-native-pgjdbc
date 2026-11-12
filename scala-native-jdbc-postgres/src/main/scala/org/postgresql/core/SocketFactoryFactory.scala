/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.core

import org.postgresql.PGProperty
import org.postgresql.ssl.LibPQFactory
import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.util.Properties
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory

/** Instantiates SocketFactory based on PGProperty.SOCKET_FACTORY.
  *
  * Note: In the libpq-backed driver, socket and SSL are managed by libpq.
  * Custom socket factories are not supported. This class preserves the API
  * surface but will throw if a custom socket factory is requested.
  */
object SocketFactoryFactory {

  @throws[PSQLException]
  def getSocketFactory(info: Properties): SocketFactory = {
    val socketFactoryClassName = PGProperty.SOCKET_FACTORY.getOrDefault(info)
    if (socketFactoryClassName == null) {
      return SocketFactory.getDefault()
    }
    // Custom socket factories require reflection (ObjectFactory.instantiate) which
    // is not available on Scala Native. libpq manages its own sockets.
    throw new PSQLException(
      GT.tr(
        "The SocketFactory class provided {0} could not be instantiated.",
        socketFactoryClassName
      ),
      PSQLState.CONNECTION_FAILURE
    )
  }

  @throws[PSQLException]
  def getSslSocketFactory(info: Properties): SSLSocketFactory = {
    val classname = PGProperty.SSL_FACTORY.getOrDefault(info)
    if (
      classname == null
      || "org.postgresql.ssl.jdbc4.LibPQFactory" == classname
      || "org.postgresql.ssl.LibPQFactory" == classname
    ) {
      return new LibPQFactory(info)
    }
    // Custom SSL socket factories require reflection which is not available on Scala Native.
    throw new PSQLException(
      GT.tr(
        "The SSLSocketFactory class provided {0} could not be instantiated.",
        classname
      ),
      PSQLState.CONNECTION_FAILURE
    )
  }
}
