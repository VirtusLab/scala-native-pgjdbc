/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.core.v3

import org.postgresql.util.internal.Nullness.castNonNull

import org.postgresql.PGProperty
import org.postgresql.core.{
  ConnectionFactory,
  PGStream,
  PgMessageType,
  ProtocolVersion,
  QueryExecutor,
  ServerVersion,
  SetupQueryRunner,
  SocketFactoryFactory,
  Tuple,
  Utils,
  Version
}
import org.postgresql.gss.MakeGSS
import org.postgresql.hostchooser.{
  CandidateHost,
  GlobalHostStatusTracker,
  HostChooser,
  HostChooserFactory,
  HostRequirement,
  HostStatus
}
import org.postgresql.jdbc.{GSSEncMode, SslMode, SslNegotiation}
import org.postgresql.plugin.AuthenticationRequestType
import org.postgresql.ssl.MakeSSL
import org.postgresql.sspi.ISSPIClient
import org.postgresql.util.{
  GT,
  HostSpec,
  MD5Digest,
  PSQLException,
  PSQLState,
  ServerErrorMessage
}
import org.postgresql.util.internal.Nullness

import java.io.IOException
import java.net.ConnectException
import java.nio.charset.StandardCharsets
import java.sql.SQLException
import java.util.{
  ArrayList,
  Arrays,
  HashMap,
  Iterator,
  List,
  Map,
  Properties,
  TimeZone
}
import java.util.function.Supplier
import java.util.logging.{Level, LogRecord, Logger}

import javax.net.SocketFactory

import scala.scalanative.reflect.Reflect
import scala.util.boundary
import scala.util.boundary.break

/** ConnectionFactory implementation for version 3 (7.4+) connections.
  *
  * @author
  *   Oliver Jowett (oliver@opencloud.com), based on the previous
  *   implementation
  */
class ConnectionFactoryImpl extends ConnectionFactory {
  import ConnectionFactoryImpl.*

  @throws[SQLException]
  @throws[IOException]
  private def tryConnect(
      info: Properties,
      socketFactory: SocketFactory,
      hostSpec: HostSpec,
      sslMode: SslMode,
      gssEncMode: GSSEncMode
  ): PGStream = {
    val connectTimeout = PGProperty.CONNECT_TIMEOUT.getInt(info) * 1000
    val user = PGProperty.USER.getOrDefault(info)
    val database = PGProperty.PG_DBNAME.getOrDefault(info)
    val sslNegotiation = SslNegotiation.of(
      Nullness.castNonNull(PGProperty.SSL_NEGOTIATION.getOrDefault(info))
    )

    if (user == null) {
      throw new PSQLException(
        GT.tr("User cannot be null"),
        PSQLState.INVALID_NAME
      )
    }
    if (database == null) {
      throw new PSQLException(
        GT.tr("Database cannot be null"),
        PSQLState.INVALID_NAME
      )
    }

    val maxSendBufferSize = PGProperty.MAX_SEND_BUFFER_SIZE.getInt(info)
    var newStream = new PGStream(
      socketFactory,
      hostSpec,
      connectTimeout,
      maxSendBufferSize
    )
    try {
      // Set the socket timeout if the "socketTimeout" property has been set.
      val socketTimeout = PGProperty.SOCKET_TIMEOUT.getInt(info)
      if (socketTimeout > 0) {
        newStream.setNetworkTimeout(socketTimeout * 1000)
      }

      val maxResultBuffer = PGProperty.MAX_RESULT_BUFFER.getOrDefault(info)
      newStream.setMaxResultBuffer(maxResultBuffer)

      // Enable TCP keep-alive probe if required.
      val requireTCPKeepAlive = PGProperty.TCP_KEEP_ALIVE.getBoolean(info)
      newStream.getSocket().setKeepAlive(requireTCPKeepAlive)

      // Enable TCP no delay if required
      val requireTCPNoDelay = PGProperty.TCP_NO_DELAY.getBoolean(info)
      newStream.getSocket().setTcpNoDelay(requireTCPNoDelay)

      // Try to set SO_SNDBUF and SO_RECVBUF socket options, if requested.
      // If receiveBufferSize and send_buffer_size are set to a value greater
      // than 0, adjust. -1 means use the system default, 0 is ignored since not
      // supported.

      // Set SO_RECVBUF read buffer size
      val receiveBufferSize = PGProperty.RECEIVE_BUFFER_SIZE.getInt(info)
      if (receiveBufferSize > -1) {
        // value of 0 not a valid buffer size value
        if (receiveBufferSize > 0) {
          newStream.getSocket().setReceiveBufferSize(receiveBufferSize)
        } else {
          LOGGER.log(
            Level.WARNING,
            "Ignore invalid value for receiveBufferSize: {0}",
            Int.box(receiveBufferSize)
          )
        }
      }

      // Set SO_SNDBUF write buffer size
      val sendBufferSize = PGProperty.SEND_BUFFER_SIZE.getInt(info)
      if (sendBufferSize > -1) {
        if (sendBufferSize > 0) {
          newStream.getSocket().setSendBufferSize(sendBufferSize)
        } else {
          LOGGER.log(
            Level.WARNING,
            "Ignore invalid value for sendBufferSize: {0}",
            Int.box(sendBufferSize)
          )
        }
      }

      if (LOGGER.isLoggable(Level.FINE)) {
        LOGGER.log(
          Level.FINE,
          "Receive Buffer Size is {0}",
          Int.box(newStream.getSocket().getReceiveBufferSize())
        )
        LOGGER.log(
          Level.FINE,
          "Send Buffer Size is {0}",
          Int.box(newStream.getSocket().getSendBufferSize())
        )
      }

      if (sslNegotiation != SslNegotiation.DIRECT) {
        newStream = enableGSSEncrypted(
          newStream,
          gssEncMode,
          hostSpec.getHost(),
          info,
          connectTimeout
        )
      }
      // if we have a security context then gss negotiation succeeded. Do not attempt SSL
      // negotiation
      if (!newStream.isGssEncrypted()) {
        // Construct and send an SSL startup packet if requested.
        newStream = enableSSL(newStream, sslMode, info, connectTimeout)
      }

      // Make sure to set network timeout again, in case the stream changed due to GSS or SSL
      if (socketTimeout > 0) {
        newStream.setNetworkTimeout(socketTimeout * 1000)
      }

      val paramList = getParametersForStartup(user.nn, database.nn, info)
      val protocolVersion = PGProperty.PROTOCOL_VERSION.getOrDefault(info)
      var protocolMajor = 3
      var protocolMinor = 0

      if (protocolVersion != null) {
        val decimal = protocolVersion.indexOf('.')
        if (decimal == -1) {
          protocolMajor = Integer.parseInt(protocolVersion)
          protocolMinor = 0
        } else {
          protocolMajor =
            Integer.parseInt(protocolVersion.substring(0, decimal))
          protocolMinor =
            Integer.parseInt(protocolVersion.substring(decimal + 1))
        }
      }

      sendStartupPacket(
        newStream,
        ProtocolVersion.fromMajorMinor(protocolMajor, protocolMinor),
        paramList
      )

      // Do authentication (until AuthenticationOk).
      doAuthentication(newStream, hostSpec.getHost(), user.nn, info)

      newStream
    } catch {
      case e: Exception =>
        closeStream(newStream)
        throw e
    }
  }

  @throws[SQLException]
  override def openConnectionImpl(
      hostSpecs: Array[HostSpec],
      info: Properties
  ): QueryExecutor = {
    val sslMode = SslMode.of(info)
    val gssEncMode = GSSEncMode.of(info)

    val targetServerTypeStr = castNonNull(
      PGProperty.TARGET_SERVER_TYPE.getOrDefault(info)
    )
    val targetServerType: HostRequirement =
      try {
        HostRequirement.getTargetServerType(targetServerTypeStr)
      } catch {
        case ex: IllegalArgumentException =>
          throw new PSQLException(
            GT.tr("Invalid targetServerType value: {0}", targetServerTypeStr),
            PSQLState.CONNECTION_UNABLE_TO_CONNECT
          )
      }

    val socketFactory = SocketFactoryFactory.getSocketFactory(info)

    val hostChooser: HostChooser =
      HostChooserFactory.createHostChooser(hostSpecs, targetServerType, info)
    val hostIter: Iterator[CandidateHost] = hostChooser.iterator()
    val knownStates: Map[HostSpec, HostStatus] =
      new HashMap[HostSpec, HostStatus]()
    // Scala Native: the Java loop's `continue` and `return queryExecutor` are if/else and the `connected` result
    // tested by the loop, not boundary/break. They sit inside try/catch and nested boundaries, where a break
    // throws boundary.Break, and on Native a throw runs the system unwinder: every connection paid for it
    // (docs/benchmark-results/2026-11-21-cpu.md).
    var connected: QueryExecutor | Null = null
    while (connected == null && hostIter.hasNext()) {
      val candidateHost = hostIter.next()
      val hostSpec = candidateHost.hostSpec
      locally {
        LOGGER.log(
          Level.FINE,
          "Trying to establish a protocol version 3 connection to {0}",
          hostSpec
        )

        // Note: per-connect-attempt status map is used here instead of GlobalHostStatusTracker
        // for the case when "no good hosts" match (e.g. all the hosts are known as "connectfail")
        // In that case, the system tries to connect to each host in order, thus it should not look into
        // GlobalHostStatusTracker
        val knownStatus = knownStates.get(hostSpec)
        if (
          knownStatus != null && !candidateHost.targetServerType
            .allowConnectingTo(knownStatus)
        ) {
          if (LOGGER.isLoggable(Level.FINER)) {
            LOGGER.log(
              Level.FINER,
              "Known status of host {0} is {1}, and required status was {2}. Will try next host",
              Array[AnyRef](
                hostSpec,
                knownStatus,
                candidateHost.targetServerType
              )
            )
          }
          // continue: try the next host
        } else {

          //
          // Establish a connection.
          //

          var newStream: PGStream | Null = null
          try {
            try {
              newStream =
                tryConnect(info, socketFactory, hostSpec, sslMode, gssEncMode)
            } catch {
              case e: SQLException =>
                if (
                  sslMode == SslMode.PREFER
                  && PSQLState.INVALID_AUTHORIZATION_SPECIFICATION
                    .getState()
                    .equals(e.getSQLState())
                ) {
                  // Try non-SSL connection to cover case like "non-ssl only db"
                  // Note: PREFER allows loss of encryption, so no significant harm is made
                  var ex: Throwable | Null = null
                  try {
                    newStream = tryConnect(
                      info,
                      socketFactory,
                      hostSpec,
                      SslMode.DISABLE,
                      gssEncMode
                    )
                    LOGGER.log(
                      Level.FINE,
                      "Downgraded to non-encrypted connection for host {0}",
                      hostSpec
                    )
                  } catch {
                    case ee: (SQLException | IOException) =>
                      ex = ee
                  }

                  if (ex != null) {
                    log(
                      Level.FINE,
                      "sslMode==PREFER, however non-SSL connection failed as well",
                      ex.nn
                    )
                    // non-SSL failed as well, so re-throw original exception
                    // Add non-SSL exception as suppressed
                    e.addSuppressed(ex.nn)
                    throw e
                  }
                } else if (
                  sslMode == SslMode.ALLOW
                  && PSQLState.INVALID_AUTHORIZATION_SPECIFICATION
                    .getState()
                    .equals(e.getSQLState())
                ) {
                  // Try using SSL
                  var ex: Throwable | Null = null
                  try {
                    newStream = tryConnect(
                      info,
                      socketFactory,
                      hostSpec,
                      SslMode.REQUIRE,
                      gssEncMode
                    )
                    LOGGER.log(
                      Level.FINE,
                      "Upgraded to encrypted connection for host {0}",
                      hostSpec
                    )
                  } catch {
                    case ee: SQLException =>
                      ex = ee
                    case ee: IOException =>
                      ex = ee // Can't use multi-catch in Java 6 :(
                  }
                  if (ex != null) {
                    log(
                      Level.FINE,
                      "sslMode==ALLOW, however SSL connection failed as well",
                      ex.nn
                    )
                    // non-SSL failed as well, so re-throw original exception
                    // Add SSL exception as suppressed
                    e.addSuppressed(ex.nn)
                    throw e
                  }

                } else {
                  throw e
                }
            }

            val cancelSignalTimeout =
              PGProperty.CANCEL_SIGNAL_TIMEOUT.getInt(info) * 1000

            // CheckerFramework can't infer newStream is non-nullable
            castNonNull(newStream)
            // Do final startup.
            val queryExecutor: QueryExecutor =
              new QueryExecutorImpl(newStream.nn, cancelSignalTimeout, info)

            // Check Primary or Secondary
            var hostStatus: HostStatus = HostStatus.ConnectOK
            if (candidateHost.targetServerType != HostRequirement.any) {
              hostStatus =
                if (isPrimary(queryExecutor)) HostStatus.Primary
                else HostStatus.Secondary
            }
            GlobalHostStatusTracker.reportHostStatus(hostSpec, hostStatus)
            knownStates.put(hostSpec, hostStatus)
            if (!candidateHost.targetServerType.allowConnectingTo(hostStatus)) {
              queryExecutor.close()
              // continue: try the next host
            } else {
              runInitialQueries(queryExecutor, info)

              // And we're done.
              connected = queryExecutor
            }
          } catch {
            case cex: ConnectException =>
              // Added by Peter Mount <peter@retep.org.uk>
              // ConnectException is thrown when the connection cannot be made.
              // we trap this an return a more meaningful message for the end user
              GlobalHostStatusTracker.reportHostStatus(
                hostSpec,
                HostStatus.ConnectFail
              )
              knownStates.put(hostSpec, HostStatus.ConnectFail)
              if (hostIter.hasNext()) {
                log(
                  Level.FINE,
                  "ConnectException occurred while connecting to {0}",
                  cex,
                  hostSpec
                )
                // still more addresses to try
              } else {
                throw new PSQLException(
                  GT.tr(
                    "Connection to {0} refused. Check that the hostname and port are correct and that the postmaster is accepting TCP/IP connections.",
                    hostSpec
                  ),
                  PSQLState.CONNECTION_UNABLE_TO_CONNECT,
                  cex
                )
              }
            case ioe: IOException =>
              closeStream(newStream)
              GlobalHostStatusTracker.reportHostStatus(
                hostSpec,
                HostStatus.ConnectFail
              )
              knownStates.put(hostSpec, HostStatus.ConnectFail)
              if (hostIter.hasNext()) {
                log(
                  Level.FINE,
                  "IOException occurred while connecting to {0}",
                  ioe,
                  hostSpec
                )
                // still more addresses to try
              } else {
                throw new PSQLException(
                  GT.tr("The connection attempt failed."),
                  PSQLState.CONNECTION_UNABLE_TO_CONNECT,
                  ioe
                )
              }
            case se: SQLException =>
              closeStream(newStream)
              GlobalHostStatusTracker.reportHostStatus(
                hostSpec,
                HostStatus.ConnectFail
              )
              knownStates.put(hostSpec, HostStatus.ConnectFail)
              if (hostIter.hasNext()) {
                log(
                  Level.FINE,
                  "SQLException occurred while connecting to {0}",
                  se,
                  hostSpec
                )
                // still more addresses to try
              } else {
                throw se
              }
          }
        }
      }
    }
    if (connected != null) {
      connected.nn
    } else {
      throw new PSQLException(
        GT.tr(
          "Could not find a server with specified targetServerType: {0}",
          targetServerType
        ),
        PSQLState.CONNECTION_UNABLE_TO_CONNECT
      )
    }
  }
}

object ConnectionFactoryImpl {

  private class StartupParam(
      private val key: String,
      private val value: String
  ) {

    override def toString(): String = this.key + "=" + this.value

    def getEncodedKey(): Array[Byte] =
      this.key.getBytes(StandardCharsets.UTF_8)

    def getEncodedValue(): Array[Byte] =
      this.value.getBytes(StandardCharsets.UTF_8)
  }

  private val LOGGER = Logger.getLogger(classOf[ConnectionFactoryImpl].getName)
  private final val AUTH_REQ_OK = 0
  @annotation.unused
  private final val AUTH_REQ_KRB4 = 1
  @annotation.unused
  private final val AUTH_REQ_KRB5 = 2
  private final val AUTH_REQ_PASSWORD = 3
  @annotation.unused
  private final val AUTH_REQ_CRYPT = 4
  private final val AUTH_REQ_MD5 = 5
  @annotation.unused
  private final val AUTH_REQ_SCM = 6
  private final val AUTH_REQ_GSS = 7
  private final val AUTH_REQ_GSS_CONTINUE = 8
  private final val AUTH_REQ_SSPI = 9
  private final val AUTH_REQ_SASL = 10
  private final val AUTH_REQ_SASL_CONTINUE = 11
  private final val AUTH_REQ_SASL_FINAL = 12

  private val IN_HOT_STANDBY = "in_hot_standby"

  /** pgjdbc: `Class.forName("org.postgresql.sspi.SSPIClient")
    * .getDeclaredConstructor(PGStream.class, String.class, boolean.class)
    * .newInstance(...)`. Scala Native has no `java.lang.reflect.Constructor`;
    * its reflective instantiation (`Reflect.lookupInstantiatableClass`, enabled
    * by `@EnableReflectiveInstantiation` on `ISSPIClient`) performs the same
    * by-name lookup and constructor selection.
    */
  private def createSSPI(
      pgStream: PGStream,
      spnServiceClass: String | Null,
      enableNegotiate: Boolean
  ): ISSPIClient = {
    try {
      val c = Reflect
        .lookupInstantiatableClass("org.postgresql.sspi.SSPIClient")
        .getOrElse(
          throw new ClassNotFoundException("org.postgresql.sspi.SSPIClient")
        )
      c.getConstructor(
        classOf[PGStream],
        classOf[String],
        classOf[Boolean]
      ).getOrElse(
        throw new NoSuchMethodException(
          "org.postgresql.sspi.SSPIClient.<init>(PGStream, String, boolean)"
        )
      ).newInstance(pgStream, spnServiceClass, enableNegotiate)
        .asInstanceOf[ISSPIClient]
    } catch {
      case e: Exception =>
        // This caught quite a lot of exceptions, but until Java 7 there is no ReflectiveOperationException
        throw new IllegalStateException(
          "Unable to load org.postgresql.sspi.SSPIClient."
            + " Please check that SSPIClient is included in your pgjdbc distribution.",
          e
        )
    }
  }

  private def getParametersForStartup(
      user: String,
      database: String,
      info: Properties
  ): List[StartupParam] = {
    val paramList: List[StartupParam] = new ArrayList[StartupParam]()
    paramList.add(new StartupParam("user", user))
    paramList.add(new StartupParam("database", database))
    paramList.add(new StartupParam("client_encoding", "UTF8"))
    paramList.add(new StartupParam("DateStyle", "ISO"))
    paramList.add(new StartupParam("TimeZone", createPostgresTimeZone()))

    val assumeVersion: Version = ServerVersion.from(
      PGProperty.ASSUME_MIN_SERVER_VERSION.getOrDefault(info)
    )

    // assumeMinServerVersion implies a minimum, not an exact version, so we will set the decimal
    // digits in runInitialQueries when we know the exact version, if needed.

    // application name is important to set as early as possible for connection logging, we set it immediately
    // if we can assume the minimum version supports doing so
    val appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    if (
      appName != null && assumeVersion
        .getVersionNum() >= ServerVersion.v9_0.getVersionNum()
    ) {
      paramList.add(new StartupParam("application_name", appName))
    }

    // probably no need to make sure the assumeVersion is 9.4 or greater. The user really wants replication.
    val replication = PGProperty.REPLICATION.getOrDefault(info)
    if (
      replication != null && assumeVersion
        .getVersionNum() >= ServerVersion.v9_4.getVersionNum()
    ) {
      paramList.add(new StartupParam("replication", replication))
    }

    val currentSchema = PGProperty.CURRENT_SCHEMA.getOrDefault(info)
    if (currentSchema != null) {
      paramList.add(new StartupParam("search_path", currentSchema))
    }

    val options = PGProperty.OPTIONS.getOrDefault(info)
    if (options != null) {
      paramList.add(new StartupParam("options", options))
    }
    paramList
  }

  private def log(
      level: Level,
      msg: String,
      thrown: Throwable,
      params: AnyRef*
  ): Unit = {
    if (LOGGER.isLoggable(level)) {
      val rec = new LogRecord(level, msg)
      // Set the loggerName of the LogRecord with the current logger
      rec.setLoggerName(LOGGER.getName())
      rec.setParameters(params.toArray)
      rec.setThrown(thrown)
      LOGGER.log(rec)
    }
  }

  /** Convert Java time zone to postgres time zone. All others stay the same
    * except that GMT+nn changes to GMT-nn and vise versa. If you provide
    * GMT+/-nn postgres uses POSIX rules which has a positive sign for west of
    * Greenwich JAVA uses ISO rules which the positive sign is east of Greenwich
    * To make matters more interesting postgres will always report in ISO
    *
    * @return
    *   The current JVM time zone in postgresql format.
    */
  private def createPostgresTimeZone(): String = {
    val tz = TimeZone.getDefault().getID()
    if (tz.length() <= 3 || !tz.startsWith("GMT")) {
      tz
    } else {
      val sign = tz.charAt(3)
      sign match {
        case '+' => "GMT-" + tz.substring(4)
        case '-' => "GMT+" + tz.substring(4)
        case _   =>
          // unknown type
          tz
      }
    }
  }

  @throws[IOException]
  @throws[PSQLException]
  private def enableGSSEncrypted(
      pgStream: PGStream,
      gssEncMode: GSSEncMode,
      host: String,
      info: Properties,
      connectTimeout: Int
  ): PGStream = boundary {

    if (gssEncMode == GSSEncMode.DISABLE) {
      break(pgStream)
    }

    if (gssEncMode == GSSEncMode.ALLOW) {
      // start with plain text and let the server request it
      break(pgStream)
    }

    /*
     at this point gssEncMode is either PREFER or REQUIRE
     libpq looks to see if there is a ticket in the cache before asking
     the server if it supports encrypted GSS connections or not.
     since the user has specifically asked or either prefer or require we can
     assume they want it.
     */
    /*
    let's see if the server will allow a GSS encrypted connection
     */
    val user = PGProperty.USER.getOrDefault(info)
    if (user == null) {
      throw new PSQLException(
        "GSSAPI encryption required but was impossible user is null",
        PSQLState.CONNECTION_REJECTED
      )
    }

    // attempt to acquire a GSS encrypted connection
    LOGGER.log(Level.FINEST, " FE=> GSSENCRequest")

    var gssTimeout = PGProperty.SSL_RESPONSE_TIMEOUT.getInt(info)
    val currentTimeout = pgStream.getNetworkTimeout()

    // if the current timeout is less than sslTimeout then
    // use the smaller timeout. We could do something tricky
    // here to not set it in that case but this is pretty readable
    if (currentTimeout > 0 && currentTimeout < gssTimeout) {
      gssTimeout = currentTimeout
    }

    pgStream.setNetworkTimeout(gssTimeout)

    // Send GSSEncryption request packet
    pgStream.sendInteger4(8)
    pgStream.sendInteger2(1234)
    pgStream.sendInteger2(5680)
    pgStream.flush()
    // Now get the response from the backend, one of N, E, S.
    val beresp = pgStream.receiveChar()
    pgStream.setNetworkTimeout(currentTimeout)
    beresp match {
      case 'E' =>
        LOGGER.log(Level.FINEST, " <=BE GSSEncrypted Error")

        // Server doesn't even know about the SSL handshake protocol
        if (gssEncMode.requireEncryption()) {
          throw new PSQLException(
            GT.tr("The server does not support GSS Encoding."),
            PSQLState.CONNECTION_REJECTED
          )
        }

        // We have to reconnect to continue.
        pgStream.close()
        val maxSendBufferSize = PGProperty.MAX_SEND_BUFFER_SIZE.getInt(info)
        break(
          new PGStream(
            pgStream.getSocketFactory(),
            pgStream.getHostSpec(),
            connectTimeout,
            maxSendBufferSize
          )
        )

      case 'N' =>
        LOGGER.log(Level.FINEST, " <=BE GSSEncrypted Refused")

        // Server does not support gss encryption
        if (gssEncMode.requireEncryption()) {
          throw new PSQLException(
            GT.tr("The server does not support GSS Encryption."),
            PSQLState.CONNECTION_REJECTED
          )
        }

        break(pgStream)

      case 'G' =>
        LOGGER.log(Level.FINEST, " <=BE GSSEncryptedOk")
        // Scala Native: the returns inside try/catch set `gssStream`, tested after it. A break inside `try`
        // throws boundary.Break, and on Native a throw runs the system unwinder
        // (docs/benchmark-results/2026-11-21-cpu.md).
        var gssStream: PGStream | Null = null
        try {
          AuthenticationPluginManager.withPassword[Unit](
            AuthenticationRequestType.GSS,
            info,
            password => {
              MakeGSS.authenticate(
                true,
                pgStream,
                host,
                user.nn,
                password,
                PGProperty.JAAS_APPLICATION_NAME.getOrDefault(info),
                PGProperty.KERBEROS_SERVER_NAME.getOrDefault(info),
                false, // TODO: fix this
                PGProperty.JAAS_LOGIN.getBoolean(info),
                PGProperty.GSS_USE_DEFAULT_CREDS.getBoolean(info),
                PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)
              )
            }
          )
          gssStream = pgStream
        } catch {
          case ex: PSQLException =>
            // allow the connection to proceed
            if (gssEncMode == GSSEncMode.PREFER) {
              // we have to reconnect to continue
              gssStream = new PGStream(pgStream, connectTimeout)
            }
        }
        if (gssStream != null) {
          break(gssStream.nn)
        }
        // fallthrough
        throw new PSQLException(
          GT.tr(
            "An error occurred while setting up the GSS Encoded connection."
          ),
          PSQLState.PROTOCOL_VIOLATION
        )

      case _ =>
        throw new PSQLException(
          GT.tr(
            "An error occurred while setting up the GSS Encoded connection."
          ),
          PSQLState.PROTOCOL_VIOLATION
        )
    }
  }

  @throws[IOException]
  @throws[PSQLException]
  private def enableSSL(
      pgStream: PGStream,
      sslMode: SslMode,
      info: Properties,
      connectTimeout: Int
  ): PGStream = boundary {
    if (sslMode == SslMode.DISABLE) {
      break(pgStream)
    }
    if (sslMode == SslMode.ALLOW) {
      // Allow ==> start with plaintext, use encryption if required by server
      break(pgStream)
    }
    val sslNegotiation = SslNegotiation.of(
      Nullness.castNonNull(PGProperty.SSL_NEGOTIATION.getOrDefault(info))
    )

    LOGGER.log(
      Level.FINEST,
      new Supplier[String] {
        override def get(): String =
          String.format(" FE=> SSLRequest %s", sslNegotiation.value())
      }
    )

    var sslTimeout = PGProperty.SSL_RESPONSE_TIMEOUT.getInt(info)
    val currentTimeout = pgStream.getNetworkTimeout()

    // if the current timeout is less than sslTimeout then
    // use the smaller timeout. We could do something tricky
    // here to not set it in that case but this is pretty readable
    if (currentTimeout > 0 && currentTimeout < sslTimeout) {
      sslTimeout = currentTimeout
    }

    pgStream.setNetworkTimeout(sslTimeout)
    if (sslNegotiation == SslNegotiation.DIRECT) {
      MakeSSL.convert(pgStream, info)
      break(pgStream)
    }
    // Send SSL request packet
    pgStream.sendInteger4(8)
    pgStream.sendInteger2(1234)
    pgStream.sendInteger2(5679)
    pgStream.flush()

    // Now get the response from the backend, one of N, E, S.
    val beresp = pgStream.receiveChar()
    pgStream.setNetworkTimeout(currentTimeout)

    beresp match {
      case 'E' =>
        LOGGER.log(Level.FINEST, " <=BE SSLError")

        // Server doesn't even know about the SSL handshake protocol
        if (sslMode.requireEncryption()) {
          throw new PSQLException(
            GT.tr("The server does not support SSL."),
            PSQLState.CONNECTION_REJECTED
          )
        }

        // We have to reconnect to continue.
        new PGStream(pgStream, connectTimeout)

      case 'N' =>
        LOGGER.log(Level.FINEST, " <=BE SSLRefused")

        // Server does not support ssl
        if (sslMode.requireEncryption()) {
          throw new PSQLException(
            GT.tr("The server does not support SSL."),
            PSQLState.CONNECTION_REJECTED
          )
        }

        pgStream

      case 'S' =>
        LOGGER.log(Level.FINEST, " <=BE SSLOk")

        // Server supports ssl
        MakeSSL.convert(pgStream, info)
        pgStream

      case _ =>
        throw new PSQLException(
          GT.tr("An error occurred while setting up the SSL connection."),
          PSQLState.PROTOCOL_VIOLATION
        )
    }
  }

  @throws[SQLException]
  @throws[IOException]
  private def sendStartupPacket(
      pgStream: PGStream,
      protocolVersion: ProtocolVersion,
      params: List[StartupParam]
  ): Unit = {
    if (LOGGER.isLoggable(Level.FINEST)) {
      val details = new java.lang.StringBuilder()
      var i = 0
      while (i < params.size()) {
        if (i != 0) {
          details.append(", ")
        }
        details.append(params.get(i).toString())
        i += 1
      }
      LOGGER.log(Level.FINEST, " FE=> StartupPacket({0})", details)
    }

    // Precalculate message length and encode params.
    var length = 4 + 4
    val encodedParams = new Array[Array[Byte]](params.size() * 2)
    var i = 0
    while (i < params.size()) {
      encodedParams(i * 2) = params.get(i).getEncodedKey()
      encodedParams(i * 2 + 1) = params.get(i).getEncodedValue()
      length += encodedParams(i * 2).length + 1 + encodedParams(
        i * 2 + 1
      ).length + 1
      i += 1
    }

    length += 1 // Terminating \0

    // Send the startup message.
    pgStream.sendInteger4(length)
    pgStream.sendInteger2(protocolVersion.getMajor()) // protocol major
    pgStream.sendInteger2(protocolVersion.getMinor()) // protocol minor
    for (encodedParam <- encodedParams) {
      pgStream.send(encodedParam)
      pgStream.sendChar(0)
    }

    pgStream.sendChar(0)
    pgStream.setProtocolVersion(protocolVersion)
    pgStream.flush()
  }

  private def getAuthenticationMethodName(authReq: Int): String =
    authReq match {
      case AUTH_REQ_OK            => "none"
      case AUTH_REQ_PASSWORD      => "password"
      case AUTH_REQ_MD5           => "md5"
      case AUTH_REQ_GSS           => "gss"
      case AUTH_REQ_SSPI          => "sspi"
      case AUTH_REQ_SASL          => "sasl"
      case AUTH_REQ_SASL_CONTINUE => "sasl-continue"
      case AUTH_REQ_SASL_FINAL    => "sasl-final"
      case _                      => String.valueOf(authReq)
    }

  @throws[IOException]
  @throws[SQLException]
  private def doAuthentication(
      pgStream: PGStream,
      host: String,
      user: String,
      info: Properties
  ): Unit = {
    // Now get the response from the backend, either an error message
    // or an authentication request

    /* SSPI negotiation state, if used */
    var sspiClient: ISSPIClient | Null = null

    /* SCRAM authentication state, if used */
    var scramAuthenticator: ScramAuthenticator | Null = null
    // TODO: figure out how to deal with new protocols
    var protocol = 3 << 16

    var saslHandshakeCompleted = false
    val channelBinding = ChannelBinding.of(info)

    try {
      boundary[Unit] { authloop ?=>
        while (true) {
          val beresp = pgStream.receiveChar()

          if (beresp == PgMessageType.NEGOTIATE_PROTOCOL_RESPONSE) {
            // Negotiate Protocol Version
            // read the length and ignore it.
            pgStream.receiveInteger4()
            protocol = pgStream.receiveInteger4()
            val numOptionsNotRecognized = pgStream.receiveInteger4()
            if (numOptionsNotRecognized > 0) {
              // do not connect and throw an error
              var errorMessage = "Protocol error, received invalid options: "
              var i = 0
              while (i < numOptionsNotRecognized) {
                errorMessage += (if (i > 0) "," else "") + pgStream
                  .receiveString()
                i += 1
              }
              LOGGER.log(Level.FINEST, errorMessage)
              throw new PSQLException(
                errorMessage,
                PSQLState.PROTOCOL_VIOLATION
              )
            }
            val major = protocol >> 16 & 0xff
            val minor = protocol & 0xff
            pgStream.setProtocolVersion(
              ProtocolVersion.fromMajorMinor(major, minor)
            )
          } else if (beresp == PgMessageType.ERROR_RESPONSE) {
            // An error occurred, so pass the error message to the
            // user.
            //
            // The most common one to be thrown here is:
            // "User authentication failed"
            //
            val elen = pgStream.receiveInteger4()

            val errorMsg =
              new ServerErrorMessage(pgStream.receiveErrorString(elen - 4))
            LOGGER.log(Level.FINEST, " <=BE ErrorMessage({0})", errorMsg)
            throw new PSQLException(
              errorMsg,
              PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)
            )

          } else if (beresp == PgMessageType.AUTHENTICATION_RESPONSE) {
            // Authentication request.
            // Get the message length
            val msgLen = pgStream.receiveInteger4()

            // Get the type of request
            val areq = pgStream.receiveInteger4()

            if (channelBinding == ChannelBinding.REQUIRE) {
              if (areq == AUTH_REQ_OK) {
                if (!saslHandshakeCompleted) {
                  throw new PSQLException(
                    GT.tr(
                      "Channel binding is required, but server skipped authentication. "
                        + "Channel binding is only supported with SCRAM authentication over encrypted connections."
                    ),
                    PSQLState.CONNECTION_REJECTED
                  )
                }
              } else if (
                areq != AUTH_REQ_SASL && areq != AUTH_REQ_SASL_CONTINUE && areq != AUTH_REQ_SASL_FINAL
              ) {
                throw new PSQLException(
                  GT.tr(
                    "Channel binding is required, but server requested ''{0}'' authentication. "
                      + "Channel binding is only supported with SCRAM authentication over encrypted connections.",
                    getAuthenticationMethodName(areq)
                  ),
                  PSQLState.CONNECTION_REJECTED
                )
              }
            }

            // Process the request.
            areq match {
              case AUTH_REQ_MD5 =>
                val md5Salt = pgStream.receive(4)
                if (LOGGER.isLoggable(Level.FINEST)) {
                  LOGGER.log(
                    Level.FINEST,
                    " <=BE AuthenticationReqMD5(salt={0})",
                    Utils.toHexString(md5Salt)
                  )
                }

                val digest = AuthenticationPluginManager
                  .withEncodedPassword[Array[Byte]](
                    AuthenticationRequestType.MD5_PASSWORD,
                    info,
                    encodedPassword =>
                      MD5Digest.encode(
                        user.getBytes(StandardCharsets.UTF_8),
                        encodedPassword,
                        md5Salt
                      )
                  )

                if (LOGGER.isLoggable(Level.FINEST)) {
                  LOGGER.log(
                    Level.FINEST,
                    " FE=> Password(md5digest={0})",
                    new String(digest, StandardCharsets.US_ASCII)
                  )
                }

                try {
                  pgStream.sendChar(PgMessageType.PASSWORD_REQUEST)
                  pgStream.sendInteger4(4 + digest.length + 1)
                  pgStream.send(digest)
                } finally {
                  Arrays.fill(digest, 0.toByte)
                }
                pgStream.sendChar(0)
                pgStream.flush()

              case AUTH_REQ_PASSWORD =>
                LOGGER.log(Level.FINEST, "<=BE AuthenticationReqPassword")
                LOGGER.log(
                  Level.FINEST,
                  " FE=> Password(password=<not shown>)"
                )

                AuthenticationPluginManager.withEncodedPassword[Unit](
                  AuthenticationRequestType.CLEARTEXT_PASSWORD,
                  info,
                  encodedPassword => {
                    pgStream.sendChar(PgMessageType.PASSWORD_REQUEST)
                    pgStream.sendInteger4(4 + encodedPassword.length + 1)
                    pgStream.send(encodedPassword)
                  }
                )
                pgStream.sendChar(0)
                pgStream.flush()

              case AUTH_REQ_GSS | AUTH_REQ_SSPI =>
                /*
                 * Use GSSAPI if requested on all platforms, via JSSE.
                 *
                 * For SSPI auth requests, if we're on Windows attempt native SSPI authentication if
                 * available, and if not disabled by setting a kerberosServerName. On other
                 * platforms, attempt JSSE GSSAPI negotiation with the SSPI server.
                 *
                 * Note that this is slightly different to libpq, which uses SSPI for GSSAPI where
                 * supported. We prefer to use the existing Java JSSE Kerberos support rather than
                 * going to native (via JNA) calls where possible, so that JSSE system properties
                 * etc continue to work normally.
                 *
                 * Note that while SSPI is often Kerberos-based there's no guarantee it will be; it
                 * may be NTLM or anything else. If the client responds to an SSPI request via
                 * GSSAPI and the other end isn't using Kerberos for SSPI then authentication will
                 * fail.
                 */
                val gsslib = PGProperty.GSS_LIB.getOrDefault(info)
                val usespnego = PGProperty.USE_SPNEGO.getBoolean(info)

                var useSSPI = false

                /*
                 * Use SSPI if we're in auto mode on windows and have a request for SSPI auth, or if
                 * it's forced. Otherwise use gssapi. If the user has specified a Kerberos server
                 * name we'll always use JSSE GSSAPI.
                 */
                if ("gssapi".equals(gsslib)) {
                  LOGGER.log(Level.FINE, "Using JSSE GSSAPI, param gsslib=gssapi")
                } else if (areq == AUTH_REQ_GSS && !"sspi".equals(gsslib)) {
                  LOGGER.log(
                    Level.FINE,
                    "Using JSSE GSSAPI, gssapi requested by server and gsslib=sspi not forced"
                  )
                } else {
                  /* Determine if SSPI is supported by the client */
                  sspiClient = createSSPI(
                    pgStream,
                    PGProperty.SSPI_SERVICE_CLASS.getOrDefault(info),
                    /* Use negotiation for SSPI, or if explicitly requested for GSS */
                    areq == AUTH_REQ_SSPI || (areq == AUTH_REQ_GSS && usespnego)
                  )

                  useSSPI = sspiClient.nn.isSSPISupported()
                  LOGGER.log(
                    Level.FINE,
                    "SSPI support detected: {0}",
                    Boolean.box(useSSPI)
                  )

                  if (!useSSPI) {
                    /* No need to dispose() if no SSPI used */
                    sspiClient = null

                    if ("sspi".equals(gsslib)) {
                      throw new PSQLException(
                        "SSPI forced with gsslib=sspi, but SSPI not available; set loglevel=2 for details",
                        PSQLState.CONNECTION_UNABLE_TO_CONNECT
                      )
                    }
                  }

                  if (LOGGER.isLoggable(Level.FINE)) {
                    LOGGER.log(
                      Level.FINE,
                      "Using SSPI: {0}, gsslib={1} and SSPI support detected",
                      Array[AnyRef](Boolean.box(useSSPI), gsslib)
                    )
                  }
                }

                if (useSSPI) {
                  /* SSPI requested and detected as available */
                  castNonNull(sspiClient).startSSPI()
                } else {
                  /* Use JGSS's GSSAPI for this request */
                  AuthenticationPluginManager.withPassword[Unit](
                    AuthenticationRequestType.GSS,
                    info,
                    password => {
                      MakeGSS.authenticate(
                        false,
                        pgStream,
                        host,
                        user,
                        password,
                        PGProperty.JAAS_APPLICATION_NAME.getOrDefault(info),
                        PGProperty.KERBEROS_SERVER_NAME.getOrDefault(info),
                        usespnego,
                        PGProperty.JAAS_LOGIN.getBoolean(info),
                        PGProperty.GSS_USE_DEFAULT_CREDS.getBoolean(info),
                        PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(info)
                      )
                    }
                  )
                }

              case AUTH_REQ_GSS_CONTINUE =>
                /*
                 * Only called for SSPI, as GSS is handled by an inner loop in MakeGSS.
                 */
                castNonNull(sspiClient).continueSSPI(msgLen - 8)

              case AUTH_REQ_SASL =>
                scramAuthenticator = AuthenticationPluginManager
                  .withPassword[ScramAuthenticator](
                    AuthenticationRequestType.SASL,
                    info,
                    password => {
                      if (password == null) {
                        throw new PSQLException(
                          GT.tr(
                            "The server requested SCRAM-based authentication, but no password was provided."
                          ),
                          PSQLState.CONNECTION_REJECTED
                        )
                      }
                      if (password.nn.length == 0) {
                        throw new PSQLException(
                          GT.tr(
                            "The server requested SCRAM-based authentication, but the password is an empty string."
                          ),
                          PSQLState.CONNECTION_REJECTED
                        )
                      }
                      new ScramAuthenticator(
                        password.nn,
                        pgStream,
                        channelBinding
                      )
                    }
                  )
                scramAuthenticator.nn.handleAuthenticationSASL()

              case AUTH_REQ_SASL_CONTINUE =>
                castNonNull(scramAuthenticator)
                  .handleAuthenticationSASLContinue(msgLen - 4 - 4)

              case AUTH_REQ_SASL_FINAL =>
                castNonNull(scramAuthenticator)
                  .handleAuthenticationSASLFinal(msgLen - 4 - 4)
                saslHandshakeCompleted = true

              case AUTH_REQ_OK =>
                /* Cleanup after successful authentication */
                LOGGER.log(Level.FINEST, " <=BE AuthenticationOk")
                break(())(using authloop) // We're done.

              case _ =>
                LOGGER.log(
                  Level.FINEST,
                  " <=BE AuthenticationReq (unsupported type {0})",
                  Int.box(areq)
                )
                throw new PSQLException(
                  GT.tr(
                    "The authentication type {0} is not supported. Check that you have configured the pg_hba.conf file to include the client''s IP address or subnet, and that it is using an authentication scheme supported by the driver.",
                    Int.box(areq)
                  ),
                  PSQLState.CONNECTION_REJECTED
                )
            }

          } else {
            throw new PSQLException(
              GT.tr("Protocol error.  Session setup failed."),
              PSQLState.PROTOCOL_VIOLATION
            )
          }
        }
      }
    } finally {
      /* Cleanup after successful or failed authentication attempts */
      if (sspiClient != null) {
        try {
          sspiClient.nn.dispose()
        } catch {
          case ex: RuntimeException =>
            LOGGER.log(
              Level.FINE,
              "Unexpected error during SSPI context disposal",
              ex
            )
        }
      }
    }
  }

  @throws[SQLException]
  private def runInitialQueries(
      queryExecutor: QueryExecutor,
      info: Properties
  ): Unit = boundary {

    // The version we assumed the server would be prior to connecting, to determine what we have already sent
    val assumeVersion: Version = ServerVersion.from(
      PGProperty.ASSUME_MIN_SERVER_VERSION.getOrDefault(info)
    )
    // The actual version we connected to
    val dbVersion = queryExecutor.getServerVersionNum()
    val sb = new java.lang.StringBuilder()

    if (dbVersion < ServerVersion.v12.getVersionNum()) {
      if (dbVersion < ServerVersion.v9_0.getVersionNum()) {
        // server version < 9 so 8.x or less
        sb.append("SET extra_float_digits = 2")
      } else {
        // server version < 12 so 9.0 - 11.x
        sb.append("SET extra_float_digits = 3")
      }
    }

    // Only need to send the application name if it's defined and wasn't already sent as a
    // startup parameter
    val appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    if (
      appName != null && assumeVersion
        .getVersionNum() < ServerVersion.v9_0.getVersionNum()
      && dbVersion >= ServerVersion.v9_0.getVersionNum()
    ) {
      if (sb.length() != 0) {
        sb.append(';')
      }
      sb.append("SET application_name = '")
      Utils.escapeLiteral(
        sb,
        appName,
        queryExecutor.getStandardConformingStrings()
      )
      sb.append("'")
    }
    if (sb.length() == 0) {
      // All the necessary parameters were set in the startup packet
      break(())
    }
    if (PGProperty.REPLICATION.getOrDefault(info) != null) {
      LOGGER.log(
        Level.FINEST,
        " FE: Replication protocol does not allow 'set ...' commands,"
          + " so skipping the following initial queries: ({0})."
          + " Consider configuring assumeMinServerVersion property so the driver"
          + " propagates the needed parameters in the startup packet",
        sb
      )
      break(())
    }

    SetupQueryRunner.run(queryExecutor, sb.toString(), false)
  }

  /** Since PG14 there is GUC_REPORT ParamStatus {@code in_hot_standby} which
    * is set to "on" when the server is in archive recovery or standby mode. In
    * driver's lingo such server is called {@link
    * org.postgresql.hostchooser.HostRequirement#secondary}. Previously {@code
    * transaction_read_only} was used as a workable substitute. However {@code
    * transaction_read_only} could have been manually overridden on the primary
    * server by database user leading to a false positives: ie server is
    * effectively read-only but technically is "primary" (not in a
    * recovery/standby mode).
    *
    * <p>This method checks whether {@code in_hot_standby} GUC was reported by
    * the server during initial connection:</p>
    *
    * <ul> <li>{@code in_hot_standby} was reported and the value was "on" then
    * the server is a replica and database is read-only by definition, false is
    * returned.</li> <li>{@code in_hot_standby} was reported and the value was
    * "off" then the server is indeed primary but database may be in read-only
    * mode nevertheless. We proceed to conservatively {@code show
    * transaction_read_only} since users may not be expecting a readonly
    * connection for {@code targetServerType=primary}</li> <li>If {@code
    * in_hot_standby} has not been reported we fallback to pre v14
    * behavior.</li> </ul>
    *
    * <p>Do not confuse {@code hot_standby} and {@code in_hot_standby}
    * ParamStatuses</p>
    *
    * @see
    *   <a
    *   href="https://www.postgresql.org/docs/current/protocol-flow.html#PROTOCOL-ASYNC">GUC_REPORT
    *   documentation</a>
    * @see
    *   <a href="https://www.postgresql.org/docs/current/hot-standby.html">Hot
    *   standby documentation</a>
    * @see
    *   <a
    *   href="https://www.postgresql.org/message-id/flat/1700970.cRWpxnom9y@hammer.magicstack.net">in_hot_standby
    *   patch thread v10</a>
    * @see
    *   <a
    *   href="https://www.postgresql.org/message-id/flat/CAF3%2BxM%2B8-ztOkaV9gHiJ3wfgENTq97QcjXQt%2BrbFQ6F7oNzt9A%40mail.gmail.com">in_hot_standby
    *   patch thread v14</a>
    */
  @throws[SQLException]
  @throws[IOException]
  private def isPrimary(queryExecutor: QueryExecutor): Boolean = {
    val inHotStandby = queryExecutor.getParameterStatus(IN_HOT_STANDBY)
    if ("on".equalsIgnoreCase(inHotStandby)) {
      false
    } else {
      val results: Tuple | Null =
        SetupQueryRunner.run(queryExecutor, "show transaction_read_only", true)
      val nonNullResults = castNonNull(results)
      val queriedTransactionReadonly =
        queryExecutor.getEncoding().decode(castNonNull(nonNullResults.get(0)))
      "off".equalsIgnoreCase(queriedTransactionReadonly)
    }
  }
}
