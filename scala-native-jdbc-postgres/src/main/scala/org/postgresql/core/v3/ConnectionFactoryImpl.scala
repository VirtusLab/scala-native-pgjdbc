/*
 * Copyright (c) 2003, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */
// Copyright (c) 2004, Open Cloud Limited.

package org.postgresql.core.v3

import org.postgresql.PGProperty
import org.postgresql.core.{
  ConnectionFactory,
  PGStream,
  ProtocolVersion,
  QueryExecutor,
  ServerVersion,
  SetupQueryRunner,
  Tuple,
  Utils,
  Version
}
import org.postgresql.hostchooser.{
  CandidateHost,
  GlobalHostStatusTracker,
  HostChooserFactory,
  HostRequirement,
  HostStatus
}
import org.postgresql.jdbc.{GSSEncMode, SslMode}
import org.postgresql.util.{GT, HostSpec, PSQLException, PSQLState}
import org.postgresql.util.internal.Nullness.castNonNull

import java.io.IOException
import java.net.ConnectException
import java.sql.SQLException
import java.util.{HashMap, Properties, TimeZone}
import java.util.logging.{Level, LogRecord, Logger}

/** ConnectionFactory implementation for version 3 (7.4+) connections.
  *
  * In the libpq-backed driver, connection establishment, SSL/GSS negotiation,
  * and authentication are all handled by libpq via PGStream. This class
  * orchestrates the host chooser logic, initial queries, and primary/secondary
  * detection.
  */
class ConnectionFactoryImpl extends ConnectionFactory {

  @throws[SQLException]
  private def tryConnect(
      info: Properties,
      hostSpec: HostSpec,
      sslMode: SslMode,
      gssEncMode: GSSEncMode
  ): PGStream = {
    val connectTimeout = PGProperty.CONNECT_TIMEOUT.getInt(info) * 1000
    val user = PGProperty.USER.getOrDefault(info)
    val database = PGProperty.PG_DBNAME.getOrDefault(info)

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

    // In the libpq-backed driver, PGStream wraps a libpq connection.
    // Connection, SSL, GSS, and authentication are all handled by libpq.
    val newStream = PGStream.connect(hostSpec, info)
    try {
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

      newStream.setProtocolVersion(
        ProtocolVersion.fromMajorMinor(protocolMajor, protocolMinor)
      )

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
    val targetServerType =
      try {
        HostRequirement.getTargetServerType(targetServerTypeStr)
      } catch {
        case ex: IllegalArgumentException =>
          throw new PSQLException(
            GT.tr("Invalid targetServerType value: {0}", targetServerTypeStr),
            PSQLState.CONNECTION_UNABLE_TO_CONNECT
          )
      }

    val hostChooser =
      HostChooserFactory.createHostChooser(hostSpecs, targetServerType, info)
    val hostIter = hostChooser.iterator()
    val knownStates = new HashMap[HostSpec, HostStatus]()

    while (hostIter.hasNext()) {
      val candidateHost = hostIter.next()
      val hostSpec = candidateHost.hostSpec
      ConnectionFactoryImpl.LOGGER.log(
        Level.FINE,
        "Trying to establish a protocol version 3 connection to {0}",
        hostSpec
      )

      val knownStatus = knownStates.get(hostSpec)
      if (
        knownStatus != null && !candidateHost.targetServerType
          .allowConnectingTo(knownStatus)
      ) {
        if (ConnectionFactoryImpl.LOGGER.isLoggable(Level.FINER)) {
          ConnectionFactoryImpl.LOGGER.log(
            Level.FINER,
            "Known status of host {0} is {1}, and required status was {2}. Will try next host",
            Array[AnyRef](hostSpec, knownStatus, candidateHost.targetServerType)
          )
        }
      } else {
        var newStream: PGStream | Null = null
        try {
          try {
            newStream = tryConnect(info, hostSpec, sslMode, gssEncMode)
          } catch {
            case e: SQLException =>
              if (
                sslMode == SslMode.PREFER
                && PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState() == e
                  .getSQLState()
              ) {
                var ex: Throwable | Null = null
                try {
                  newStream =
                    tryConnect(info, hostSpec, SslMode.DISABLE, gssEncMode)
                  ConnectionFactoryImpl.LOGGER.log(
                    Level.FINE,
                    "Downgraded to non-encrypted connection for host {0}",
                    hostSpec
                  )
                } catch {
                  case ee: (SQLException | IOException) => ex = ee
                }
                if (ex != null) {
                  ConnectionFactoryImpl.log(
                    Level.FINE,
                    "sslMode==PREFER, however non-SSL connection failed as well",
                    ex
                  )
                  e.addSuppressed(ex)
                  throw e
                }
              } else if (
                sslMode == SslMode.ALLOW
                && PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState() == e
                  .getSQLState()
              ) {
                var ex: Throwable | Null = null
                try {
                  newStream =
                    tryConnect(info, hostSpec, SslMode.REQUIRE, gssEncMode)
                  ConnectionFactoryImpl.LOGGER.log(
                    Level.FINE,
                    "Upgraded to encrypted connection for host {0}",
                    hostSpec
                  )
                } catch {
                  case ee: (SQLException | IOException) => ex = ee
                }
                if (ex != null) {
                  ConnectionFactoryImpl.log(
                    Level.FINE,
                    "sslMode==ALLOW, however SSL connection failed as well",
                    ex
                  )
                  e.addSuppressed(ex)
                  throw e
                }
              } else {
                throw e
              }
          }

          val cancelSignalTimeout =
            PGProperty.CANCEL_SIGNAL_TIMEOUT.getInt(info) * 1000
          val ns = castNonNull(newStream)
          val queryExecutor =
            new QueryExecutorImpl(ns, cancelSignalTimeout, info)

          // Check Primary or Secondary
          var hostStatus: HostStatus = HostStatus.ConnectOK
          if (candidateHost.targetServerType != HostRequirement.any) {
            hostStatus =
              if (ConnectionFactoryImpl.isPrimary(queryExecutor))
                HostStatus.Primary
              else HostStatus.Secondary
          }
          GlobalHostStatusTracker.reportHostStatus(hostSpec, hostStatus)
          knownStates.put(hostSpec, hostStatus)
          if (!candidateHost.targetServerType.allowConnectingTo(hostStatus)) {
            queryExecutor.close()
          } else {
            ConnectionFactoryImpl.runInitialQueries(queryExecutor, info)
            return queryExecutor
          }
        } catch {
          case cex: ConnectException =>
            GlobalHostStatusTracker.reportHostStatus(
              hostSpec,
              HostStatus.ConnectFail
            )
            knownStates.put(hostSpec, HostStatus.ConnectFail)
            if (hostIter.hasNext()) {
              ConnectionFactoryImpl.log(
                Level.FINE,
                "ConnectException occurred while connecting to {0}",
                cex,
                hostSpec
              )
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
              ConnectionFactoryImpl.log(
                Level.FINE,
                "IOException occurred while connecting to {0}",
                ioe,
                hostSpec
              )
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
              ConnectionFactoryImpl.log(
                Level.FINE,
                "SQLException occurred while connecting to {0}",
                se,
                hostSpec
              )
            } else {
              throw se
            }
        }
      }
    }
    throw new PSQLException(
      GT.tr(
        "Could not find a server with specified targetServerType: {0}",
        targetServerType
      ),
      PSQLState.CONNECTION_UNABLE_TO_CONNECT
    )
  }
}

object ConnectionFactoryImpl {
  private val LOGGER = Logger.getLogger(classOf[ConnectionFactoryImpl].getName)
  private val IN_HOT_STANDBY = "in_hot_standby"

  private def log(
      level: Level,
      msg: String,
      thrown: Throwable,
      params: AnyRef*
  ): Unit = {
    if (!LOGGER.isLoggable(level)) return
    val rec = new LogRecord(level, msg)
    rec.setLoggerName(LOGGER.getName())
    rec.setParameters(params.toArray)
    rec.setThrown(thrown)
    LOGGER.log(rec)
  }

  /** Convert Java time zone to postgres time zone.
    */
  private[v3] def createPostgresTimeZone(): String = {
    val tz = TimeZone.getDefault().getID()
    if (tz.length() <= 3 || !tz.startsWith("GMT")) return tz
    val sign = tz.charAt(3)
    val start = sign match {
      case '+' => "GMT-"
      case '-' => "GMT+"
      case _   => return tz
    }
    start + tz.substring(4)
  }

  private def getParametersForStartup(
      user: String,
      database: String,
      info: Properties
  ): java.util.List[Array[String]] = {
    val paramList = new java.util.ArrayList[Array[String]]()
    paramList.add(Array("user", user))
    paramList.add(Array("database", database))
    paramList.add(Array("client_encoding", "UTF8"))
    paramList.add(Array("DateStyle", "ISO"))
    paramList.add(Array("TimeZone", createPostgresTimeZone()))

    val assumeVersion = ServerVersion.from(
      PGProperty.ASSUME_MIN_SERVER_VERSION.getOrDefault(info)
    )

    val appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    if (
      appName != null && assumeVersion
        .getVersionNum() >= ServerVersion.v9_0.getVersionNum()
    ) {
      paramList.add(Array("application_name", appName))
    }

    val replication = PGProperty.REPLICATION.getOrDefault(info)
    if (
      replication != null && assumeVersion
        .getVersionNum() >= ServerVersion.v9_4.getVersionNum()
    ) {
      paramList.add(Array("replication", replication))
    }

    val currentSchema = PGProperty.CURRENT_SCHEMA.getOrDefault(info)
    if (currentSchema != null) {
      paramList.add(Array("search_path", currentSchema))
    }

    val options = PGProperty.OPTIONS.getOrDefault(info)
    if (options != null) {
      paramList.add(Array("options", options))
    }
    paramList
  }

  @throws[SQLException]
  private def runInitialQueries(
      queryExecutor: QueryExecutor,
      info: Properties
  ): Unit = {
    val assumeVersion = ServerVersion.from(
      PGProperty.ASSUME_MIN_SERVER_VERSION.getOrDefault(info)
    )
    val dbVersion = queryExecutor.getServerVersionNum()
    val sb = new StringBuilder()

    if (dbVersion < ServerVersion.v12.getVersionNum()) {
      if (dbVersion < ServerVersion.v9_0.getVersionNum()) {
        sb.append("SET extra_float_digits = 2")
      } else {
        sb.append("SET extra_float_digits = 3")
      }
    }

    val appName = PGProperty.APPLICATION_NAME.getOrDefault(info)
    if (
      appName != null && assumeVersion
        .getVersionNum() < ServerVersion.v9_0.getVersionNum()
      && dbVersion >= ServerVersion.v9_0.getVersionNum()
    ) {
      if (sb.length() != 0) sb.append(';')
      sb.append("SET application_name = '")
      Utils.escapeLiteral(
        sb,
        appName,
        queryExecutor.getStandardConformingStrings()
      )
      sb.append("'")
    }

    if (sb.length() == 0) return

    if (PGProperty.REPLICATION.getOrDefault(info) != null) {
      LOGGER.log(
        Level.FINEST,
        " FE: Replication protocol does not allow 'set ...' commands,"
          + " so skipping the following initial queries: ({0})."
          + " Consider configuring assumeMinServerVersion property so the driver"
          + " propagates the needed parameters in the startup packet",
        sb
      )
      return
    }

    SetupQueryRunner.run(queryExecutor, sb.toString(), false)
  }

  @throws[SQLException]
  @throws[IOException]
  private def isPrimary(queryExecutor: QueryExecutor): Boolean = {
    val inHotStandby = queryExecutor.getParameterStatus(IN_HOT_STANDBY)
    if ("on".equalsIgnoreCase(inHotStandby)) return false

    val results =
      SetupQueryRunner.run(queryExecutor, "show transaction_read_only", true)
    val nonNullResults = castNonNull(results)
    val queriedTransactionReadonly =
      queryExecutor.getEncoding().decode(castNonNull(nonNullResults.get(0)))
    "off".equalsIgnoreCase(queriedTransactionReadonly)
  }
}
