/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core

import org.postgresql.PGProperty
import org.postgresql.ssl.LibPQFactory
import org.postgresql.util.{GT, ObjectFactory, PSQLException, PSQLState}

import java.util.Properties
import javax.net.SocketFactory
import javax.net.ssl.SSLSocketFactory

/** Instantiates [[SocketFactory]] based on the `PGProperty#SOCKET_FACTORY`. */
class SocketFactoryFactory

object SocketFactoryFactory {

  /** Instantiates [[SocketFactory]] based on the `PGProperty#SOCKET_FACTORY`.
    *
    * @param info
    *   connection properties
    * @return
    *   socket factory
    * @throws PSQLException
    *   if something goes wrong
    */
  @throws[PSQLException]
  def getSocketFactory(info: Properties): SocketFactory = {
    // Socket factory
    val socketFactoryClassName = PGProperty.SOCKET_FACTORY.getOrDefault(info)
    if (socketFactoryClassName == null) {
      SocketFactory.getDefault()
    } else {
      try {
        ObjectFactory.instantiate(
          classOf[SocketFactory],
          socketFactoryClassName,
          info,
          true,
          PGProperty.SOCKET_FACTORY_ARG.getOrDefault(info)
        )
      } catch {
        case e: Exception =>
          throw new PSQLException(
            GT.tr(
              "The SocketFactory class provided {0} could not be instantiated.",
              socketFactoryClassName
            ),
            PSQLState.CONNECTION_FAILURE,
            e
          )
      }
    }
  }

  /** Instantiates [[SSLSocketFactory]] based on the `PGProperty#SSL_FACTORY`.
    *
    * @param info
    *   connection properties
    * @return
    *   SSL socket factory
    * @throws PSQLException
    *   if something goes wrong
    */
  @throws[PSQLException]
  def getSslSocketFactory(info: Properties): SSLSocketFactory = {
    val classname = PGProperty.SSL_FACTORY.getOrDefault(info)
    if (
      classname == null
      || "org.postgresql.ssl.jdbc4.LibPQFactory" == classname
      || "org.postgresql.ssl.LibPQFactory" == classname
    ) {
      new LibPQFactory(info)
    } else {
      try {
        ObjectFactory.instantiate(
          classOf[SSLSocketFactory],
          classname,
          info,
          true,
          PGProperty.SSL_FACTORY_ARG.getOrDefault(info)
        )
      } catch {
        case e: Exception =>
          throw new PSQLException(
            GT.tr(
              "The SSLSocketFactory class provided {0} could not be instantiated.",
              classname
            ),
            PSQLState.CONNECTION_FAILURE,
            e
          )
      }
    }
  }
}
