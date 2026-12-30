/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ds.common

import org.postgresql.util.internal.Nullness.castNonNull

import org.postgresql.Driver
import org.postgresql.PGProperty
import org.postgresql.jdbc.AutoSave
import org.postgresql.jdbc.PreferQueryMode
import org.postgresql.util.ExpressionProperties
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState
import org.postgresql.util.URLCoder

import java.io.IOException
import java.io.ObjectInputStream
import java.io.ObjectOutputStream
import java.io.PrintWriter
import java.lang.StringBuilder
import java.sql.Connection
import java.sql.DriverManager
import java.sql.SQLException
import java.util.Arrays
import java.util.Properties
import java.util.logging.Level
import java.util.logging.Logger

import javax.naming.NamingException
import javax.naming.RefAddr
import javax.naming.Reference
import javax.naming.Referenceable
import javax.naming.StringRefAddr
import javax.sql.CommonDataSource

/** Base class for data sources and related classes.
  *
  * @author
  *   Aaron Mulder (ammulder@chariotsolutions.com)
  */
abstract class BaseDataSource extends CommonDataSource with Referenceable {
  import BaseDataSource._

  // Scala Native: Java runs the static initializer when the class is initialized, before the first
  // instance is created; a Scala companion object is initialized only when referenced. The
  // constructor references the companion so the driver is loaded at the same point as in pgjdbc.
  BaseDataSource.ensureInitialized()

  // Standard properties, defined in the JDBC 2.0 Optional Package spec
  private var serverNames: Array[String] = Array[String]("localhost")
  private var databaseName: String | Null = ""
  private var user: String | Null = null
  private var password: String | Null = null
  private var portNumbers: Array[Int] = Array[Int](0)

  // Map for all other properties
  private var properties: Properties = new Properties()

  /** Gets a connection to the PostgreSQL database. The database is identified by the DataSource
    * properties serverName, databaseName, and portNumber. The user to connect as is identified by
    * the DataSource properties user and password.
    *
    * @return
    *   A valid database connection.
    * @throws SQLException
    *   Occurs when the database connection cannot be established.
    */
  @throws[SQLException]
  def getConnection(): Connection =
    getConnection(user, password)

  /** Gets a connection to the PostgreSQL database. The database is identified by the DataSource
    * properties serverName, databaseName, and portNumber. The user to connect as is identified by
    * the arguments user and password, which override the DataSource properties by the same name.
    *
    * @param user
    *   user
    * @param password
    *   password
    * @return
    *   A valid database connection.
    * @throws SQLException
    *   Occurs when the database connection cannot be established.
    */
  @throws[SQLException]
  def getConnection(user: String | Null, password: String | Null): Connection = {
    try {
      val con = DriverManager.getConnection(getUrl(), user, password)
      if (LOGGER.isLoggable(Level.FINE)) {
        LOGGER.log(
          Level.FINE,
          "Created a {0} for {1} at {2}",
          Array[AnyRef](getDescription(), user.asInstanceOf[AnyRef], getUrl())
        )
      }
      con
    } catch {
      case e: SQLException =>
        LOGGER.log(
          Level.FINE,
          "Failed to create a {0} for {1} at {2}: {3}",
          Array[AnyRef](getDescription(), user.asInstanceOf[AnyRef], getUrl(), e)
        )
        throw e
    }
  }

  /** This implementation don't use a LogWriter. */
  override def getLogWriter(): PrintWriter | Null =
    null

  /** This implementation don't use a LogWriter.
    *
    * @param printWriter
    *   Not used
    */
  override def setLogWriter(printWriter: PrintWriter | Null): Unit = {
    // NOOP
  }

  /** Gets the name of the host the PostgreSQL database is running on.
    *
    * @return
    *   name of the host the PostgreSQL database is running on
    * @deprecated
    *   use {@link #getServerNames()}
    */
  @deprecated("use getServerNames()", "")
  def getServerName(): String =
    serverNames(0)

  /** Gets the name of the host(s) the PostgreSQL database is running on.
    *
    * @return
    *   name of the host(s) the PostgreSQL database is running on
    */
  def getServerNames(): Array[String] =
    serverNames

  /** Sets the name of the host the PostgreSQL database is running on. If this is changed, it will
    * only affect future calls to getConnection. The default value is {@code localhost}.
    *
    * @param serverName
    *   name of the host the PostgreSQL database is running on
    * @deprecated
    *   use {@link #setServerNames(String[])}
    */
  @deprecated("use setServerNames(String[])", "")
  def setServerName(serverName: String): Unit =
    this.setServerNames(Array[String](serverName))

  /** Sets the name of the host(s) the PostgreSQL database is running on. If this is changed, it will
    * only affect future calls to getConnection. The default value is {@code localhost}.
    *
    * @param serverNames
    *   name of the host(s) the PostgreSQL database is running on
    */
  def setServerNames(serverNamesIn: Array[String] | Null): Unit = {
    var serverNames = serverNamesIn
    if (serverNames == null || serverNames.length == 0) {
      this.serverNames = Array[String]("localhost")
    } else {
      serverNames = serverNames.clone()
      var i = 0
      while (i < serverNames.length) {
        val serverName = serverNames(i)
        if (serverName == null || "".equals(serverName)) {
          serverNames(i) = "localhost"
        }
        i += 1
      }
      this.serverNames = serverNames
    }
  }

  /** Gets the name of the PostgreSQL database, running on the server identified by the serverName
    * property.
    *
    * @return
    *   name of the PostgreSQL database
    */
  def getDatabaseName(): String | Null =
    databaseName

  /** Sets the name of the PostgreSQL database, running on the server identified by the serverName
    * property. If this is changed, it will only affect future calls to getConnection.
    *
    * @param databaseName
    *   name of the PostgreSQL database
    */
  def setDatabaseName(databaseName: String | Null): Unit =
    this.databaseName = databaseName

  /** Gets a description of this DataSource-ish thing. Must be customized by subclasses.
    *
    * @return
    *   description of this DataSource-ish thing
    */
  def getDescription(): String

  /** Gets the user to connect as by default. If this is not specified, you must use the
    * getConnection method which takes a user and password as parameters.
    *
    * @return
    *   user to connect as by default
    */
  def getUser(): String | Null =
    user

  /** Sets the user to connect as by default. If this is not specified, you must use the
    * getConnection method which takes a user and password as parameters. If this is changed, it will
    * only affect future calls to getConnection.
    *
    * @param user
    *   user to connect as by default
    */
  def setUser(user: String | Null): Unit =
    this.user = user

  /** Gets the password to connect with by default. If this is not specified but a password is needed
    * to log in, you must use the getConnection method which takes a user and password as parameters.
    *
    * @return
    *   password to connect with by default
    */
  def getPassword(): String | Null =
    password

  /** Sets the password to connect with by default. If this is not specified but a password is needed
    * to log in, you must use the getConnection method which takes a user and password as parameters.
    * If this is changed, it will only affect future calls to getConnection.
    *
    * @param password
    *   password to connect with by default
    */
  def setPassword(password: String | Null): Unit =
    this.password = password

  /** Gets the port which the PostgreSQL server is listening on for TCP/IP connections.
    *
    * @return
    *   The port, or 0 if the default port will be used.
    * @deprecated
    *   use {@link #getPortNumbers()}
    */
  @deprecated("use getPortNumbers()", "")
  def getPortNumber(): Int = {
    if (portNumbers == null || portNumbers.length == 0) {
      0
    } else {
      portNumbers(0)
    }
  }

  /** Gets the port(s) which the PostgreSQL server is listening on for TCP/IP connections.
    *
    * @return
    *   The port(s), or 0 if the default port will be used.
    */
  def getPortNumbers(): Array[Int] =
    portNumbers

  /** Sets the port which the PostgreSQL server is listening on for TCP/IP connections. Be sure the
    * -i flag is passed to postmaster when PostgreSQL is started. If this is not set, or set to 0, the
    * default port will be used.
    *
    * @param portNumber
    *   port which the PostgreSQL server is listening on for TCP/IP
    * @deprecated
    *   use {@link #setPortNumbers(int[])}
    */
  @deprecated("use setPortNumbers(int[])", "")
  def setPortNumber(portNumber: Int): Unit =
    setPortNumbers(Array[Int](portNumber))

  /** Sets the port(s) which the PostgreSQL server is listening on for TCP/IP connections. Be sure the
    * -i flag is passed to postmaster when PostgreSQL is started. If this is not set, or set to 0, the
    * default port will be used.
    *
    * @param portNumbers
    *   port(s) which the PostgreSQL server is listening on for TCP/IP
    */
  def setPortNumbers(portNumbersIn: Array[Int] | Null): Unit = {
    var portNumbers = portNumbersIn
    if (portNumbers == null || portNumbers.length == 0) {
      portNumbers = Array[Int](0)
    }
    this.portNumbers = Arrays.copyOf(portNumbers, portNumbers.length)
  }

  /** @return
    *   command line options for this connection
    */
  def getOptions(): String | Null =
    PGProperty.OPTIONS.getOrDefault(properties)

  /** Set command line options for this connection
    *
    * @param options
    *   string to set options to
    */
  def setOptions(options: String | Null): Unit =
    PGProperty.OPTIONS.set(properties, options)

  /** @return
    *   login timeout
    * @see
    *   PGProperty#LOGIN_TIMEOUT
    */
  override def getLoginTimeout(): Int =
    PGProperty.LOGIN_TIMEOUT.getIntNoCheck(properties)

  /** @param loginTimeout
    *   login timeout
    * @see
    *   PGProperty#LOGIN_TIMEOUT
    */
  override def setLoginTimeout(loginTimeout: Int): Unit =
    PGProperty.LOGIN_TIMEOUT.set(properties, loginTimeout)

  /** @return
    *   connect timeout
    * @see
    *   PGProperty#CONNECT_TIMEOUT
    */
  def getConnectTimeout(): Int =
    PGProperty.CONNECT_TIMEOUT.getIntNoCheck(properties)

  /** @param connectTimeout
    *   connect timeout
    * @see
    *   PGProperty#CONNECT_TIMEOUT
    */
  def setConnectTimeout(connectTimeout: Int): Unit =
    PGProperty.CONNECT_TIMEOUT.set(properties, connectTimeout)

  /** @return
    *   GSS ResponseTimeout
    * @see
    *   PGProperty#GSS_RESPONSE_TIMEOUT
    */
  def getGssResponseTimeout(): Int =
    PGProperty.GSS_RESPONSE_TIMEOUT.getIntNoCheck(properties)

  /** @param gssResponseTimeout
    *   gss response timeout
    * @see
    *   PGProperty#GSS_RESPONSE_TIMEOUT
    */
  def setGssResponseTimeout(gssResponseTimeout: Int): Unit =
    PGProperty.GSS_RESPONSE_TIMEOUT.set(properties, gssResponseTimeout)

  /** @return
    *   SSL ResponseTimeout
    * @see
    *   PGProperty#SSL_RESPONSE_TIMEOUT
    */
  def getSslResponseTimeout(): Int =
    PGProperty.SSL_RESPONSE_TIMEOUT.getIntNoCheck(properties)

  /** @param sslResponseTimeout
    *   ssl response timeout
    * @see
    *   PGProperty#SSL_RESPONSE_TIMEOUT
    */
  def setSslResponseTimeout(sslResponseTimeout: Int): Unit =
    PGProperty.SSL_RESPONSE_TIMEOUT.set(properties, sslResponseTimeout)

  /** @return
    *   protocol version
    * @see
    *   PGProperty#PROTOCOL_VERSION
    */
  def getProtocolVersion(): Int = {
    if (!PGProperty.PROTOCOL_VERSION.isPresent(properties)) {
      0
    } else {
      PGProperty.PROTOCOL_VERSION.getIntNoCheck(properties)
    }
  }

  /** @param protocolVersion
    *   protocol version
    * @see
    *   PGProperty#PROTOCOL_VERSION
    */
  def setProtocolVersion(protocolVersion: Int): Unit = {
    if (protocolVersion == 0) {
      PGProperty.PROTOCOL_VERSION.set(properties, null: String | Null)
    } else {
      PGProperty.PROTOCOL_VERSION.set(properties, protocolVersion)
    }
  }

  /** @return
    *   quoteReturningIdentifiers
    * @see
    *   PGProperty#QUOTE_RETURNING_IDENTIFIERS
    */
  def getQuoteReturningIdentifiers(): Boolean =
    PGProperty.QUOTE_RETURNING_IDENTIFIERS.getBoolean(properties)

  /** @param quoteIdentifiers
    *   indicate whether to quote identifiers
    * @see
    *   PGProperty#QUOTE_RETURNING_IDENTIFIERS
    */
  def setQuoteReturningIdentifiers(quoteIdentifiers: Boolean): Unit =
    PGProperty.QUOTE_RETURNING_IDENTIFIERS.set(properties, quoteIdentifiers)

  /** @return
    *   receive buffer size
    * @see
    *   PGProperty#RECEIVE_BUFFER_SIZE
    */
  def getReceiveBufferSize(): Int =
    PGProperty.RECEIVE_BUFFER_SIZE.getIntNoCheck(properties)

  /** @param nbytes
    *   receive buffer size
    * @see
    *   PGProperty#RECEIVE_BUFFER_SIZE
    */
  def setReceiveBufferSize(nbytes: Int): Unit =
    PGProperty.RECEIVE_BUFFER_SIZE.set(properties, nbytes)

  /** @return
    *   send buffer size
    * @see
    *   PGProperty#SEND_BUFFER_SIZE
    */
  def getSendBufferSize(): Int =
    PGProperty.SEND_BUFFER_SIZE.getIntNoCheck(properties)

  /** @param nbytes
    *   send buffer size
    * @see
    *   PGProperty#SEND_BUFFER_SIZE
    */
  def setSendBufferSize(nbytes: Int): Unit =
    PGProperty.SEND_BUFFER_SIZE.set(properties, nbytes)

  /** @return
    *   send max buffer size
    * @see
    *   PGProperty#MAX_SEND_BUFFER_SIZE
    */
  def getMaxSendBufferSize(): Int =
    PGProperty.MAX_SEND_BUFFER_SIZE.getIntNoCheck(properties)

  /** @param nbytes
    *   send max buffer size
    * @see
    *   PGProperty#MAX_SEND_BUFFER_SIZE
    */
  def setMaxSendBufferSize(nbytes: Int): Unit =
    PGProperty.MAX_SEND_BUFFER_SIZE.set(properties, nbytes)

  /** @param count
    *   prepare threshold
    * @see
    *   PGProperty#PREPARE_THRESHOLD
    */
  def setPrepareThreshold(count: Int): Unit =
    PGProperty.PREPARE_THRESHOLD.set(properties, count)

  /** @return
    *   prepare threshold
    * @see
    *   PGProperty#PREPARE_THRESHOLD
    */
  def getPrepareThreshold(): Int =
    PGProperty.PREPARE_THRESHOLD.getIntNoCheck(properties)

  /** @return
    *   prepared statement cache size (number of statements per connection)
    * @see
    *   PGProperty#PREPARED_STATEMENT_CACHE_QUERIES
    */
  def getPreparedStatementCacheQueries(): Int =
    PGProperty.PREPARED_STATEMENT_CACHE_QUERIES.getIntNoCheck(properties)

  /** @param cacheSize
    *   prepared statement cache size (number of statements per connection)
    * @see
    *   PGProperty#PREPARED_STATEMENT_CACHE_QUERIES
    */
  def setPreparedStatementCacheQueries(cacheSize: Int): Unit =
    PGProperty.PREPARED_STATEMENT_CACHE_QUERIES.set(properties, cacheSize)

  /** @return
    *   prepared statement cache size (number of megabytes per connection)
    * @see
    *   PGProperty#PREPARED_STATEMENT_CACHE_SIZE_MIB
    */
  def getPreparedStatementCacheSizeMiB(): Int =
    PGProperty.PREPARED_STATEMENT_CACHE_SIZE_MIB.getIntNoCheck(properties)

  /** @param cacheSize
    *   statement cache size (number of megabytes per connection)
    * @see
    *   PGProperty#PREPARED_STATEMENT_CACHE_SIZE_MIB
    */
  def setPreparedStatementCacheSizeMiB(cacheSize: Int): Unit =
    PGProperty.PREPARED_STATEMENT_CACHE_SIZE_MIB.set(properties, cacheSize)

  /** @return
    *   database metadata cache fields size (number of fields cached per connection)
    * @see
    *   PGProperty#DATABASE_METADATA_CACHE_FIELDS
    */
  def getDatabaseMetadataCacheFields(): Int =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS.getIntNoCheck(properties)

  /** @param cacheSize
    *   database metadata cache fields size (number of fields cached per connection)
    * @see
    *   PGProperty#DATABASE_METADATA_CACHE_FIELDS
    */
  def setDatabaseMetadataCacheFields(cacheSize: Int): Unit =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS.set(properties, cacheSize)

  /** @return
    *   database metadata cache fields size (number of megabytes per connection)
    * @see
    *   PGProperty#DATABASE_METADATA_CACHE_FIELDS_MIB
    */
  def getDatabaseMetadataCacheFieldsMiB(): Int =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS_MIB.getIntNoCheck(properties)

  /** @param cacheSize
    *   database metadata cache fields size (number of megabytes per connection)
    * @see
    *   PGProperty#DATABASE_METADATA_CACHE_FIELDS_MIB
    */
  def setDatabaseMetadataCacheFieldsMiB(cacheSize: Int): Unit =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS_MIB.set(properties, cacheSize)

  /** @param fetchSize
    *   default fetch size
    * @see
    *   PGProperty#DEFAULT_ROW_FETCH_SIZE
    */
  def setDefaultRowFetchSize(fetchSize: Int): Unit =
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, fetchSize)

  /** @return
    *   default fetch size
    * @see
    *   PGProperty#DEFAULT_ROW_FETCH_SIZE
    */
  def getDefaultRowFetchSize(): Int =
    PGProperty.DEFAULT_ROW_FETCH_SIZE.getIntNoCheck(properties)

  /** @param seconds
    *   default query timeout
    * @see
    *   PGProperty#QUERY_TIMEOUT
    */
  def setQueryTimeout(seconds: Int): Unit =
    PGProperty.QUERY_TIMEOUT.set(properties, seconds)

  /** @return
    *   default query timeout
    * @see
    *   PGProperty#QUERY_TIMEOUT
    */
  def getQueryTimeout(): Int =
    PGProperty.QUERY_TIMEOUT.getIntNoCheck(properties)

  /** @param unknownLength
    *   unknown length
    * @see
    *   PGProperty#UNKNOWN_LENGTH
    */
  def setUnknownLength(unknownLength: Int): Unit =
    PGProperty.UNKNOWN_LENGTH.set(properties, unknownLength)

  /** @return
    *   unknown length
    * @see
    *   PGProperty#UNKNOWN_LENGTH
    */
  def getUnknownLength(): Int =
    PGProperty.UNKNOWN_LENGTH.getIntNoCheck(properties)

  /** @param seconds
    *   socket timeout
    * @see
    *   PGProperty#SOCKET_TIMEOUT
    */
  def setSocketTimeout(seconds: Int): Unit =
    PGProperty.SOCKET_TIMEOUT.set(properties, seconds)

  /** @return
    *   socket timeout
    * @see
    *   PGProperty#SOCKET_TIMEOUT
    */
  def getSocketTimeout(): Int =
    PGProperty.SOCKET_TIMEOUT.getIntNoCheck(properties)

  /** @param seconds
    *   timeout that is used for sending cancel command
    * @see
    *   PGProperty#CANCEL_SIGNAL_TIMEOUT
    */
  def setCancelSignalTimeout(seconds: Int): Unit =
    PGProperty.CANCEL_SIGNAL_TIMEOUT.set(properties, seconds)

  /** @return
    *   timeout that is used for sending cancel command in seconds
    * @see
    *   PGProperty#CANCEL_SIGNAL_TIMEOUT
    */
  def getCancelSignalTimeout(): Int =
    PGProperty.CANCEL_SIGNAL_TIMEOUT.getIntNoCheck(properties)

  /** @param enabled
    *   if SSL is enabled
    * @see
    *   PGProperty#SSL
    */
  def setSsl(enabled: Boolean): Unit = {
    if (enabled) {
      PGProperty.SSL.set(properties, true)
    } else {
      PGProperty.SSL.set(properties, false)
    }
  }

  /** @return
    *   true if SSL is enabled
    * @see
    *   PGProperty#SSL
    */
  def getSsl(): Boolean = {
    // "true" if "ssl" is set but empty
    PGProperty.SSL.getBoolean(properties) || "".equals(PGProperty.SSL.getOrDefault(properties))
  }

  /** @param classname
    *   SSL factory class name
    * @see
    *   PGProperty#SSL_FACTORY
    */
  def setSslfactory(classname: String): Unit =
    PGProperty.SSL_FACTORY.set(properties, classname)

  /** @return
    *   SSL factory class name
    * @see
    *   PGProperty#SSL_FACTORY
    */
  def getSslfactory(): String | Null =
    PGProperty.SSL_FACTORY.getOrDefault(properties)

  /** @return
    *   SSL mode
    * @see
    *   PGProperty#SSL_MODE
    */
  def getSslMode(): String | Null =
    PGProperty.SSL_MODE.getOrDefault(properties)

  /** @param mode
    *   SSL mode
    * @see
    *   PGProperty#SSL_MODE
    */
  def setSslMode(mode: String | Null): Unit =
    PGProperty.SSL_MODE.set(properties, mode)

  /** @return
    *   SSL mode
    * @see
    *   PGProperty#SSL_FACTORY_ARG
    */
  def getSslFactoryArg(): String | Null =
    PGProperty.SSL_FACTORY_ARG.getOrDefault(properties)

  /** @param arg
    *   argument forwarded to SSL factory
    * @see
    *   PGProperty#SSL_FACTORY_ARG
    */
  def setSslFactoryArg(arg: String | Null): Unit =
    PGProperty.SSL_FACTORY_ARG.set(properties, arg)

  /** @return
    *   argument forwarded to SSL factory
    * @see
    *   PGProperty#SSL_HOSTNAME_VERIFIER
    */
  def getSslHostnameVerifier(): String | Null =
    PGProperty.SSL_HOSTNAME_VERIFIER.getOrDefault(properties)

  /** @param className
    *   SSL hostname verifier
    * @see
    *   PGProperty#SSL_HOSTNAME_VERIFIER
    */
  def setSslHostnameVerifier(className: String | Null): Unit =
    PGProperty.SSL_HOSTNAME_VERIFIER.set(properties, className)

  /** @return
    *   className SSL hostname verifier
    * @see
    *   PGProperty#SSL_CERT
    */
  def getSslCert(): String | Null =
    PGProperty.SSL_CERT.getOrDefault(properties)

  /** @param file
    *   SSL certificate
    * @see
    *   PGProperty#SSL_CERT
    */
  def setSslCert(file: String | Null): Unit =
    PGProperty.SSL_CERT.set(properties, file)

  /** @return
    *   SSL certificate
    * @see
    *   PGProperty#SSL_KEY
    */
  def getSslKey(): String | Null =
    PGProperty.SSL_KEY.getOrDefault(properties)

  /** @param file
    *   SSL key
    * @see
    *   PGProperty#SSL_KEY
    */
  def setSslKey(file: String | Null): Unit =
    PGProperty.SSL_KEY.set(properties, file)

  /** @return
    *   SSL root certificate
    * @see
    *   PGProperty#SSL_ROOT_CERT
    */
  def getSslRootCert(): String | Null =
    PGProperty.SSL_ROOT_CERT.getOrDefault(properties)

  /** @param file
    *   SSL root certificate
    * @see
    *   PGProperty#SSL_ROOT_CERT
    */
  def setSslRootCert(file: String | Null): Unit =
    PGProperty.SSL_ROOT_CERT.set(properties, file)

  /** @param sslNegotiation
    *   one of SSLNegotiation.POSTGRES or SSLNegotiation.DIRECT
    * @see
    *   PGProperty#SSL_NEGOTIATION
    */
  def setSslNegotiation(sslNegotiation: String | Null): Unit =
    PGProperty.SSL_NEGOTIATION.set(properties, sslNegotiation)

  /** @return
    *   SSL Negotiation scheme
    * @see
    *   PGProperty#SSL_NEGOTIATION
    */
  def getSslNegotiation(): String =
    castNonNull(PGProperty.SSL_NEGOTIATION.getOrDefault(properties))

  /** @return
    *   SSL password
    * @see
    *   PGProperty#SSL_PASSWORD
    */
  def getSslPassword(): String | Null =
    PGProperty.SSL_PASSWORD.getOrDefault(properties)

  /** @param password
    *   SSL password
    * @see
    *   PGProperty#SSL_PASSWORD
    */
  def setSslPassword(password: String | Null): Unit =
    PGProperty.SSL_PASSWORD.set(properties, password)

  /** @return
    *   SSL password callback
    * @see
    *   PGProperty#SSL_PASSWORD_CALLBACK
    */
  def getSslPasswordCallback(): String | Null =
    PGProperty.SSL_PASSWORD_CALLBACK.getOrDefault(properties)

  /** @param className
    *   SSL password callback class name
    * @see
    *   PGProperty#SSL_PASSWORD_CALLBACK
    */
  def setSslPasswordCallback(className: String | Null): Unit =
    PGProperty.SSL_PASSWORD_CALLBACK.set(properties, className)

  /** @param applicationName
    *   application name
    * @see
    *   PGProperty#APPLICATION_NAME
    */
  def setApplicationName(applicationName: String | Null): Unit =
    PGProperty.APPLICATION_NAME.set(properties, applicationName)

  /** @return
    *   application name
    * @see
    *   PGProperty#APPLICATION_NAME
    */
  def getApplicationName(): String =
    castNonNull(PGProperty.APPLICATION_NAME.getOrDefault(properties))

  /** @param targetServerType
    *   target server type
    * @see
    *   PGProperty#TARGET_SERVER_TYPE
    */
  def setTargetServerType(targetServerType: String | Null): Unit =
    PGProperty.TARGET_SERVER_TYPE.set(properties, targetServerType)

  /** @return
    *   target server type
    * @see
    *   PGProperty#TARGET_SERVER_TYPE
    */
  def getTargetServerType(): String =
    castNonNull(PGProperty.TARGET_SERVER_TYPE.getOrDefault(properties))

  /** @param loadBalanceHosts
    *   load balance hosts
    * @see
    *   PGProperty#LOAD_BALANCE_HOSTS
    */
  def setLoadBalanceHosts(loadBalanceHosts: Boolean): Unit =
    PGProperty.LOAD_BALANCE_HOSTS.set(properties, loadBalanceHosts)

  /** @return
    *   load balance hosts
    * @see
    *   PGProperty#LOAD_BALANCE_HOSTS
    */
  def getLoadBalanceHosts(): Boolean =
    PGProperty.LOAD_BALANCE_HOSTS.isPresent(properties)

  /** @param hostRecheckSeconds
    *   host recheck seconds
    * @see
    *   PGProperty#HOST_RECHECK_SECONDS
    */
  def setHostRecheckSeconds(hostRecheckSeconds: Int): Unit =
    PGProperty.HOST_RECHECK_SECONDS.set(properties, hostRecheckSeconds)

  /** @return
    *   host recheck seconds
    * @see
    *   PGProperty#HOST_RECHECK_SECONDS
    */
  def getHostRecheckSeconds(): Int =
    PGProperty.HOST_RECHECK_SECONDS.getIntNoCheck(properties)

  /** @param enabled
    *   if TCP keep alive should be enabled
    * @see
    *   PGProperty#TCP_KEEP_ALIVE
    */
  def setTcpKeepAlive(enabled: Boolean): Unit =
    PGProperty.TCP_KEEP_ALIVE.set(properties, enabled)

  /** @return
    *   true if TCP keep alive is enabled
    * @see
    *   PGProperty#TCP_KEEP_ALIVE
    */
  def getTcpKeepAlive(): Boolean =
    PGProperty.TCP_KEEP_ALIVE.getBoolean(properties)

  /** @param enabled
    *   if TCP no delay should be enabled
    * @see
    *   PGProperty#TCP_NO_DELAY
    */
  def setTcpNoDelay(enabled: Boolean): Unit =
    PGProperty.TCP_NO_DELAY.set(properties, enabled)

  /** @return
    *   true if TCP no delay is enabled
    * @see
    *   PGProperty#TCP_NO_DELAY
    */
  def getTcpNoDelay(): Boolean =
    PGProperty.TCP_NO_DELAY.getBoolean(properties)

  /** @param enabled
    *   if binary transfer should be enabled
    * @see
    *   PGProperty#BINARY_TRANSFER
    */
  def setBinaryTransfer(enabled: Boolean): Unit =
    PGProperty.BINARY_TRANSFER.set(properties, enabled)

  /** @return
    *   true if binary transfer is enabled
    * @see
    *   PGProperty#BINARY_TRANSFER
    */
  def getBinaryTransfer(): Boolean =
    PGProperty.BINARY_TRANSFER.getBoolean(properties)

  /** @param oidList
    *   list of OIDs that are allowed to use binary transfer
    * @see
    *   PGProperty#BINARY_TRANSFER_ENABLE
    */
  def setBinaryTransferEnable(oidList: String | Null): Unit =
    PGProperty.BINARY_TRANSFER_ENABLE.set(properties, oidList)

  /** @return
    *   list of OIDs that are allowed to use binary transfer
    * @see
    *   PGProperty#BINARY_TRANSFER_ENABLE
    */
  def getBinaryTransferEnable(): String =
    castNonNull(PGProperty.BINARY_TRANSFER_ENABLE.getOrDefault(properties))

  /** @param oidList
    *   list of OIDs that are not allowed to use binary transfer
    * @see
    *   PGProperty#BINARY_TRANSFER_DISABLE
    */
  def setBinaryTransferDisable(oidList: String | Null): Unit =
    PGProperty.BINARY_TRANSFER_DISABLE.set(properties, oidList)

  /** @return
    *   list of OIDs that are not allowed to use binary transfer
    * @see
    *   PGProperty#BINARY_TRANSFER_DISABLE
    */
  def getBinaryTransferDisable(): String =
    castNonNull(PGProperty.BINARY_TRANSFER_DISABLE.getOrDefault(properties))

  /** @return
    *   string type
    * @see
    *   PGProperty#STRING_TYPE
    */
  def getStringType(): String | Null =
    PGProperty.STRING_TYPE.getOrDefault(properties)

  /** @param stringType
    *   string type
    * @see
    *   PGProperty#STRING_TYPE
    */
  def setStringType(stringType: String | Null): Unit =
    PGProperty.STRING_TYPE.set(properties, stringType)

  /** @return
    *   true if column sanitizer is disabled
    * @see
    *   PGProperty#DISABLE_COLUMN_SANITISER
    */
  def isColumnSanitiserDisabled(): Boolean =
    PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(properties)

  /** @return
    *   true if column sanitizer is disabled
    * @see
    *   PGProperty#DISABLE_COLUMN_SANITISER
    */
  def getDisableColumnSanitiser(): Boolean =
    PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(properties)

  /** @param disableColumnSanitiser
    *   if column sanitizer should be disabled
    * @see
    *   PGProperty#DISABLE_COLUMN_SANITISER
    */
  def setDisableColumnSanitiser(disableColumnSanitiser: Boolean): Unit =
    PGProperty.DISABLE_COLUMN_SANITISER.set(properties, disableColumnSanitiser)

  /** @return
    *   convertBooleanToNumeric
    * @see
    *   PGProperty#CONVERT_BOOLEAN_TO_NUMERIC
    */
  def getConvertBooleanToNumeric(): Boolean =
    PGProperty.CONVERT_BOOLEAN_TO_NUMERIC.getBoolean(properties)

  /** @param convertBooleanToNumeric
    *   convertBooleanToNumeric
    * @see
    *   PGProperty#CONVERT_BOOLEAN_TO_NUMERIC
    */
  def setConvertBooleanToNumeric(convertBooleanToNumeric: Boolean): Unit =
    PGProperty.CONVERT_BOOLEAN_TO_NUMERIC.set(properties, convertBooleanToNumeric)

  /** @return
    *   current schema
    * @see
    *   PGProperty#CURRENT_SCHEMA
    */
  def getCurrentSchema(): String | Null =
    PGProperty.CURRENT_SCHEMA.getOrDefault(properties)

  /** @param currentSchema
    *   current schema
    * @see
    *   PGProperty#CURRENT_SCHEMA
    */
  def setCurrentSchema(currentSchema: String | Null): Unit =
    PGProperty.CURRENT_SCHEMA.set(properties, currentSchema)

  /** @return
    *   true if connection is readonly
    * @see
    *   PGProperty#READ_ONLY
    */
  def getReadOnly(): Boolean =
    PGProperty.READ_ONLY.getBoolean(properties)

  /** @param readOnly
    *   if connection should be readonly
    * @see
    *   PGProperty#READ_ONLY
    */
  def setReadOnly(readOnly: Boolean): Unit =
    PGProperty.READ_ONLY.set(properties, readOnly)

  /** @return
    *   The behavior when set read only
    * @see
    *   PGProperty#READ_ONLY_MODE
    */
  def getReadOnlyMode(): String =
    castNonNull(PGProperty.READ_ONLY_MODE.getOrDefault(properties))

  /** @param mode
    *   the behavior when set read only
    * @see
    *   PGProperty#READ_ONLY_MODE
    */
  def setReadOnlyMode(mode: String | Null): Unit =
    PGProperty.READ_ONLY_MODE.set(properties, mode)

  /** @return
    *   true if driver should log unclosed connections
    * @see
    *   PGProperty#LOG_UNCLOSED_CONNECTIONS
    */
  def getLogUnclosedConnections(): Boolean =
    PGProperty.LOG_UNCLOSED_CONNECTIONS.getBoolean(properties)

  /** @param enabled
    *   true if driver should log unclosed connections
    * @see
    *   PGProperty#LOG_UNCLOSED_CONNECTIONS
    */
  def setLogUnclosedConnections(enabled: Boolean): Unit =
    PGProperty.LOG_UNCLOSED_CONNECTIONS.set(properties, enabled)

  /** @return
    *   true if driver should log include detail in server error messages
    * @see
    *   PGProperty#LOG_SERVER_ERROR_DETAIL
    */
  def getLogServerErrorDetail(): Boolean =
    PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(properties)

  /** @param enabled
    *   true if driver should include detail in server error messages
    * @see
    *   PGProperty#LOG_SERVER_ERROR_DETAIL
    */
  def setLogServerErrorDetail(enabled: Boolean): Unit =
    PGProperty.LOG_SERVER_ERROR_DETAIL.set(properties, enabled)

  /** @return
    *   assumed minimal server version
    * @see
    *   PGProperty#ASSUME_MIN_SERVER_VERSION
    */
  def getAssumeMinServerVersion(): String | Null =
    PGProperty.ASSUME_MIN_SERVER_VERSION.getOrDefault(properties)

  /** @param minVersion
    *   assumed minimal server version
    * @see
    *   PGProperty#ASSUME_MIN_SERVER_VERSION
    */
  def setAssumeMinServerVersion(minVersion: String | Null): Unit =
    PGProperty.ASSUME_MIN_SERVER_VERSION.set(properties, minVersion)

  /** This is important in pool-by-transaction scenarios in order to make sure that all the
    * statements reaches the same connection that is being initialized. If set then we will group the
    * startup parameters in a transaction
    * @return
    *   whether to group startup parameters or not
    * @see
    *   PGProperty#GROUP_STARTUP_PARAMETERS
    * @deprecated
    *   since we can send the startup parameters as a multistatment transaction
    */
  @deprecated("since we can send the startup parameters as a multistatment transaction", "")
  def getGroupStartupParameters(): Boolean =
    PGProperty.GROUP_STARTUP_PARAMETERS.getBoolean(properties)

  /** @param groupStartupParameters
    *   whether to group startup Parameters in a transaction or not
    * @see
    *   PGProperty#GROUP_STARTUP_PARAMETERS
    * @deprecated
    *   since we can send the startup parameters as a multistatment transaction
    */
  @deprecated("since we can send the startup parameters as a multistatment transaction", "")
  def setGroupStartupParameters(groupStartupParameters: Boolean): Unit =
    PGProperty.GROUP_STARTUP_PARAMETERS.set(properties, groupStartupParameters)

  /** @return
    *   JAAS application name
    * @see
    *   PGProperty#JAAS_APPLICATION_NAME
    */
  def getJaasApplicationName(): String | Null =
    PGProperty.JAAS_APPLICATION_NAME.getOrDefault(properties)

  /** @param name
    *   JAAS application name
    * @see
    *   PGProperty#JAAS_APPLICATION_NAME
    */
  def setJaasApplicationName(name: String | Null): Unit =
    PGProperty.JAAS_APPLICATION_NAME.set(properties, name)

  /** @return
    *   true if perform JAAS login before GSS authentication
    * @see
    *   PGProperty#JAAS_LOGIN
    */
  def getJaasLogin(): Boolean =
    PGProperty.JAAS_LOGIN.getBoolean(properties)

  /** @param doLogin
    *   true if perform JAAS login before GSS authentication
    * @see
    *   PGProperty#JAAS_LOGIN
    */
  def setJaasLogin(doLogin: Boolean): Unit =
    PGProperty.JAAS_LOGIN.set(properties, doLogin)

  /** @return
    *   true if using default GSS credentials
    * @see
    *   PGProperty#GSS_USE_DEFAULT_CREDS
    */
  def getGssUseDefaultCreds(): Boolean =
    PGProperty.GSS_USE_DEFAULT_CREDS.getBoolean(properties)

  /** @param gssUseDefaultCreds
    *   true if using default GSS credentials
    * @see
    *   PGProperty#GSS_USE_DEFAULT_CREDS
    */
  def setGssUseDefaultCreds(gssUseDefaultCreds: Boolean): Unit =
    PGProperty.GSS_USE_DEFAULT_CREDS.set(properties, gssUseDefaultCreds)

  /** @return
    *   Kerberos server name
    * @see
    *   PGProperty#KERBEROS_SERVER_NAME
    */
  def getKerberosServerName(): String | Null =
    PGProperty.KERBEROS_SERVER_NAME.getOrDefault(properties)

  /** @param serverName
    *   Kerberos server name
    * @see
    *   PGProperty#KERBEROS_SERVER_NAME
    */
  def setKerberosServerName(serverName: String | Null): Unit =
    PGProperty.KERBEROS_SERVER_NAME.set(properties, serverName)

  /** @return
    *   true if use SPNEGO
    * @see
    *   PGProperty#USE_SPNEGO
    */
  def getUseSpNego(): Boolean =
    PGProperty.USE_SPNEGO.getBoolean(properties)

  /** @param use
    *   true if use SPNEGO
    * @see
    *   PGProperty#USE_SPNEGO
    */
  def setUseSpNego(use: Boolean): Unit =
    PGProperty.USE_SPNEGO.set(properties, use)

  /** @return
    *   GSS mode: auto, sspi, or gssapi
    * @see
    *   PGProperty#GSS_LIB
    */
  def getGssLib(): String | Null =
    PGProperty.GSS_LIB.getOrDefault(properties)

  /** @param lib
    *   GSS mode: auto, sspi, or gssapi
    * @see
    *   PGProperty#GSS_LIB
    */
  def setGssLib(lib: String | Null): Unit =
    PGProperty.GSS_LIB.set(properties, lib)

  /** @return
    *   GSS encryption mode: disable, prefer or require
    */
  def getGssEncMode(): String =
    castNonNull(PGProperty.GSS_ENC_MODE.getOrDefault(properties))

  /** @param mode
    *   encryption mode: disable, prefer or require
    */
  def setGssEncMode(mode: String | Null): Unit =
    PGProperty.GSS_ENC_MODE.set(properties, mode)

  /** @return
    *   SSPI service class
    * @see
    *   PGProperty#SSPI_SERVICE_CLASS
    */
  def getSspiServiceClass(): String | Null =
    PGProperty.SSPI_SERVICE_CLASS.getOrDefault(properties)

  /** @param serviceClass
    *   SSPI service class
    * @see
    *   PGProperty#SSPI_SERVICE_CLASS
    */
  def setSspiServiceClass(serviceClass: String | Null): Unit =
    PGProperty.SSPI_SERVICE_CLASS.set(properties, serviceClass)

  /** @return
    *   if connection allows encoding changes
    * @see
    *   PGProperty#ALLOW_ENCODING_CHANGES
    */
  def getAllowEncodingChanges(): Boolean =
    PGProperty.ALLOW_ENCODING_CHANGES.getBoolean(properties)

  /** @param allow
    *   if connection allows encoding changes
    * @see
    *   PGProperty#ALLOW_ENCODING_CHANGES
    */
  def setAllowEncodingChanges(allow: Boolean): Unit =
    PGProperty.ALLOW_ENCODING_CHANGES.set(properties, allow)

  /** @return
    *   socket factory class name
    * @see
    *   PGProperty#SOCKET_FACTORY
    */
  def getSocketFactory(): String | Null =
    PGProperty.SOCKET_FACTORY.getOrDefault(properties)

  /** @param socketFactoryClassName
    *   socket factory class name
    * @see
    *   PGProperty#SOCKET_FACTORY
    */
  def setSocketFactory(socketFactoryClassName: String | Null): Unit =
    PGProperty.SOCKET_FACTORY.set(properties, socketFactoryClassName)

  /** @return
    *   socket factory argument
    * @see
    *   PGProperty#SOCKET_FACTORY_ARG
    */
  def getSocketFactoryArg(): String | Null =
    PGProperty.SOCKET_FACTORY_ARG.getOrDefault(properties)

  /** @param socketFactoryArg
    *   socket factory argument
    * @see
    *   PGProperty#SOCKET_FACTORY_ARG
    */
  def setSocketFactoryArg(socketFactoryArg: String | Null): Unit =
    PGProperty.SOCKET_FACTORY_ARG.set(properties, socketFactoryArg)

  /** @param replication
    *   set to 'database' for logical replication or 'true' for physical replication
    * @see
    *   PGProperty#REPLICATION
    */
  def setReplication(replication: String | Null): Unit =
    PGProperty.REPLICATION.set(properties, replication)

  /** @return
    *   'select', "callIfNoReturn', or 'call'
    * @see
    *   PGProperty#ESCAPE_SYNTAX_CALL_MODE
    */
  def getEscapeSyntaxCallMode(): String =
    castNonNull(PGProperty.ESCAPE_SYNTAX_CALL_MODE.getOrDefault(properties))

  /** @param callMode
    *   the call mode to use for JDBC escape call syntax
    * @see
    *   PGProperty#ESCAPE_SYNTAX_CALL_MODE
    */
  def setEscapeSyntaxCallMode(callMode: String | Null): Unit =
    PGProperty.ESCAPE_SYNTAX_CALL_MODE.set(properties, callMode)

  /** @return
    *   null, 'database', or 'true
    * @see
    *   PGProperty#REPLICATION
    */
  def getReplication(): String | Null =
    PGProperty.REPLICATION.getOrDefault(properties)

  /** @return
    *   the localSocketAddress
    * @see
    *   PGProperty#LOCAL_SOCKET_ADDRESS
    */
  def getLocalSocketAddress(): String | Null =
    PGProperty.LOCAL_SOCKET_ADDRESS.getOrDefault(properties)

  /** @param localSocketAddress
    *   local address to bind client side to
    * @see
    *   PGProperty#LOCAL_SOCKET_ADDRESS
    */
  def setLocalSocketAddress(localSocketAddress: String): Unit =
    PGProperty.LOCAL_SOCKET_ADDRESS.set(properties, localSocketAddress)

  /** This property is no longer used by the driver and will be ignored.
    * @return
    *   loggerLevel in properties
    * @deprecated
    *   Configure via java.util.logging
    */
  @deprecated("Configure via java.util.logging", "")
  def getLoggerLevel(): String | Null =
    PGProperty.LOGGER_LEVEL.getOrDefault(properties)

  /** This property is no longer used by the driver and will be ignored.
    * @param loggerLevel
    *   loggerLevel to set, will be ignored
    * @deprecated
    *   Configure via java.util.logging
    */
  @deprecated("Configure via java.util.logging", "")
  def setLoggerLevel(loggerLevel: String | Null): Unit =
    PGProperty.LOGGER_LEVEL.set(properties, loggerLevel)

  /** This property is no longer used by the driver and will be ignored.
    * @return
    *   loggerFile in properties
    * @deprecated
    *   Configure via java.util.logging
    */
  @deprecated("Configure via java.util.logging", "")
  def getLoggerFile(): String | Null = {
    val exprProps = new ExpressionProperties(properties, System.getProperties())
    PGProperty.LOGGER_FILE.getOrDefault(exprProps)
  }

  /** This property is no longer used by the driver and will be ignored.
    * @param loggerFile
    *   will be ignored
    * @deprecated
    *   Configure via java.util.logging
    */
  @deprecated("Configure via java.util.logging", "")
  def setLoggerFile(loggerFile: String | Null): Unit =
    PGProperty.LOGGER_FILE.set(properties, loggerFile)

  /** @return
    *   Channel binding option
    * @see
    *   PGProperty#CHANNEL_BINDING
    */
  def getChannelBinding(): String | Null =
    PGProperty.CHANNEL_BINDING.getOrDefault(properties)

  /** @param channelBinding
    *   Channel binding option
    * @see
    *   PGProperty#CHANNEL_BINDING
    */
  def setChannelBinding(channelBinding: String | Null): Unit =
    PGProperty.CHANNEL_BINDING.set(properties, channelBinding)

  /** Generates a {@link DriverManager} URL from the other properties supplied.
    *
    * @return
    *   {@link DriverManager} URL from the other properties supplied
    */
  def getUrl(): String = {
    val url = new StringBuilder(100)
    url.append("jdbc:postgresql://")
    var i = 0
    while (i < serverNames.length) {
      if (i > 0) {
        url.append(",")
      }
      url.append(serverNames(i))
      if (portNumbers != null) {
        if (serverNames.length != portNumbers.length) {
          throw new IllegalArgumentException(
            String.format(
              "Invalid argument: number of port %s entries must equal number of serverNames %s",
              Arrays.toString(portNumbers),
              Arrays.toString(serverNames.asInstanceOf[Array[AnyRef]])
            )
          )
        }
        if (portNumbers.length >= i && portNumbers(i) != 0) {
          url.append(":").append(portNumbers(i))
        }

      }
      i += 1
    }
    url.append("/")
    if (databaseName != null) {
      url.append(URLCoder.encode(databaseName))
    }

    val query = new StringBuilder(100)
    for (property <- PGProperty.values) {
      if (property.isPresent(properties)) {
        if (query.length() != 0) {
          query.append("&")
        }
        query.append(property.getName())
        query.append("=")
        val value = castNonNull(property.getOrDefault(properties))
        query.append(URLCoder.encode(value))
      }
    }

    if (query.length() > 0) {
      url.append("?")
      url.append(query)
    }

    url.toString()
  }

  /** Generates a {@link DriverManager} URL from the other properties supplied.
    *
    * @return
    *   {@link DriverManager} URL from the other properties supplied
    */
  def getURL(): String =
    getUrl()

  /** Sets properties from a {@link DriverManager} URL.
    *
    * @param url
    *   properties to set
    */
  def setUrl(url: String): Unit = {

    val p = Driver.parseURL(url, null)

    if (p == null) {
      throw new IllegalArgumentException("URL invalid " + url)
    }
    for (property <- PGProperty.values) {
      if (!this.properties.containsKey(property.getName())) {
        setProperty(property, property.getOrDefault(p))
      }
    }
  }

  /** Sets properties from a {@link DriverManager} URL. Added to follow convention used in other
    * DBMS.
    *
    * @param url
    *   properties to set
    */
  def setURL(url: String): Unit =
    setUrl(url)

  /** @return
    *   the class name to use for the Authentication Plugin. This can be null in which case the
    *   default password authentication plugin will be used
    */
  def getAuthenticationPluginClassName(): String | Null =
    PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.getOrDefault(properties)

  /** @param className
    *   name of a class which implements {@link org.postgresql.plugin.AuthenticationPlugin} This
    *   class will be used to get the encoded bytes to be sent to the server as the password to
    *   authenticate the user.
    */
  def setAuthenticationPluginClassName(className: String): Unit =
    PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.set(properties, className)

  @throws[SQLException]
  def getProperty(name: String): String | Null = {
    val pgProperty = PGProperty.forName(name)
    if (pgProperty != null) {
      getProperty(pgProperty)
    } else {
      throw new PSQLException(
        GT.tr("Unsupported property name: {0}", name),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
  }

  @throws[SQLException]
  def setProperty(name: String, value: String | Null): Unit = {
    val pgProperty = PGProperty.forName(name)
    if (pgProperty != null) {
      setProperty(pgProperty, value)
    } else {
      throw new PSQLException(
        GT.tr("Unsupported property name: {0}", name),
        PSQLState.INVALID_PARAMETER_VALUE
      )
    }
  }

  def getProperty(property: PGProperty): String | Null =
    property.getOrDefault(properties)

  def setProperty(property: PGProperty, value: String | Null): Unit = {
    if (value == null) {
      // TODO: this is not consistent with PGProperty.PROPERTY.set(prop, null)
      // PGProperty removes an entry for put(null) call, however here we just ignore null
      ()
    } else {
      property match {
        case PGProperty.PG_HOST =>
          setServerNames(value.split(","))
        case PGProperty.PG_PORT =>
          val ps = value.split(",")
          val ports = new Array[Int](ps.length)
          var i = 0
          while (i < ps.length) {
            try {
              ports(i) = Integer.parseInt(ps(i))
            } catch {
              case e: NumberFormatException =>
                ports(i) = 0
            }
            i += 1
          }
          setPortNumbers(ports)
        case PGProperty.PG_DBNAME =>
          setDatabaseName(value)
        case PGProperty.USER =>
          setUser(value)
        case PGProperty.PASSWORD =>
          setPassword(value)
        case _ =>
          properties.setProperty(property.getName(), value)
      }
    }
  }

  /** Generates a reference using the appropriate object factory.
    *
    * @return
    *   reference using the appropriate object factory
    */
  protected def createReference(): Reference =
    new Reference(getClass().getName(), classOf[PGObjectFactory].getName(), null)

  @throws[NamingException]
  override def getReference(): Reference = {
    val ref = createReference()
    val serverString = new StringBuilder()
    var i = 0
    while (i < serverNames.length) {
      if (i > 0) {
        serverString.append(",")
      }
      val serverName = serverNames(i)
      serverString.append(serverName)
      i += 1
    }
    ref.add(new StringRefAddr("serverName", serverString.toString()))

    val portString = new StringBuilder()
    i = 0
    while (i < portNumbers.length) {
      if (i > 0) {
        portString.append(",")
      }
      val p = portNumbers(i)
      portString.append(Integer.toString(p))
      i += 1
    }
    ref.add(new StringRefAddr("portNumber", portString.toString()))
    ref.add(new StringRefAddr("databaseName", databaseName))
    if (user != null) {
      ref.add(new StringRefAddr("user", user))
    }
    if (password != null) {
      ref.add(new StringRefAddr("password", password))
    }

    for (property <- PGProperty.values) {
      if (property.isPresent(properties)) {
        val value = castNonNull(property.getOrDefault(properties))
        ref.add(new StringRefAddr(property.getName(), value))
      }
    }

    ref
  }

  def setFromReference(ref: Reference): Unit = {
    databaseName = getReferenceProperty(ref, "databaseName")
    val portNumberString = getReferenceProperty(ref, "portNumber")
    if (portNumberString != null) {
      val ps = portNumberString.split(",")
      val ports = new Array[Int](ps.length)
      var i = 0
      while (i < ps.length) {
        try {
          ports(i) = Integer.parseInt(ps(i))
        } catch {
          case e: NumberFormatException =>
            ports(i) = 0
        }
        i += 1
      }
      setPortNumbers(ports)
    } else {
      setPortNumbers(null)
    }
    val serverName = castNonNull(getReferenceProperty(ref, "serverName"))
    setServerNames(serverName.split(","))

    for (property <- PGProperty.values) {
      setProperty(property, getReferenceProperty(ref, property.getName()))
    }
  }

  @throws[IOException]
  protected def writeBaseObject(out: ObjectOutputStream): Unit = {
    out.writeObject(serverNames)
    out.writeObject(databaseName)
    out.writeObject(user)
    out.writeObject(password)
    out.writeObject(portNumbers)

    out.writeObject(properties)
  }

  @throws[IOException]
  @throws[ClassNotFoundException]
  protected def readBaseObject(in: ObjectInputStream): Unit = {
    serverNames = in.readObject().asInstanceOf[Array[String]]
    databaseName = in.readObject().asInstanceOf[String | Null]
    user = in.readObject().asInstanceOf[String | Null]
    password = in.readObject().asInstanceOf[String | Null]
    portNumbers = in.readObject().asInstanceOf[Array[Int]]

    properties = in.readObject().asInstanceOf[Properties]
  }

  // Scala Native: Java object serialization does not exist (javalib has no object streams; the
  // core module's ObjectOutputStream/ObjectInputStream stubs throw on writeObject/readObject), so
  // the round trip through writeBaseObject/readBaseObject cannot run. This copies exactly the fields writeBaseObject writes, giving the same result
  // as deserializing them: fresh copies of both arrays and of the Properties (same entries), the
  // immutable Strings shared. pgjdbc's body:
  //   ByteArrayOutputStream baos = new ByteArrayOutputStream();
  //   ObjectOutputStream oos = new ObjectOutputStream(baos);
  //   source.writeBaseObject(oos);
  //   oos.close();
  //   ByteArrayInputStream bais = new ByteArrayInputStream(baos.toByteArray());
  //   ObjectInputStream ois = new ObjectInputStream(bais);
  //   readBaseObject(ois);
  @throws[IOException]
  @throws[ClassNotFoundException]
  def initializeFrom(source: BaseDataSource): Unit = {
    // Read every source field first, as writeBaseObject completes before readBaseObject starts
    // (matters when source eq this).
    val srcServerNames = source.serverNames
    val srcDatabaseName = source.databaseName
    val srcUser = source.user
    val srcPassword = source.password
    val srcPortNumbers = source.portNumbers
    val srcProperties = source.properties

    serverNames = if (srcServerNames == null) null else srcServerNames.clone()
    databaseName = srcDatabaseName
    user = srcUser
    password = srcPassword
    portNumbers = if (srcPortNumbers == null) null else srcPortNumbers.clone()

    val copy = new Properties()
    if (srcProperties != null) {
      val it = srcProperties.entrySet().iterator()
      while (it.hasNext()) {
        val entry = it.next()
        copy.put(entry.getKey(), entry.getValue())
      }
      properties = copy
    } else {
      properties = null
    }
  }

  /** @return
    *   preferred query execution mode
    * @see
    *   PGProperty#PREFER_QUERY_MODE
    */
  def getPreferQueryMode(): PreferQueryMode =
    PreferQueryMode.of(
      castNonNull(PGProperty.PREFER_QUERY_MODE.getOrDefault(properties))
    )

  /** @param preferQueryMode
    *   extended, simple, extendedForPrepared, or extendedCacheEverything
    * @see
    *   PGProperty#PREFER_QUERY_MODE
    */
  def setPreferQueryMode(preferQueryMode: PreferQueryMode): Unit =
    PGProperty.PREFER_QUERY_MODE.set(properties, preferQueryMode.value())

  /** @return
    *   connection configuration regarding automatic per-query savepoints
    * @see
    *   PGProperty#AUTOSAVE
    */
  def getAutosave(): AutoSave =
    AutoSave.of(castNonNull(PGProperty.AUTOSAVE.getOrDefault(properties)))

  /** @param autoSave
    *   connection configuration regarding automatic per-query savepoints
    * @see
    *   PGProperty#AUTOSAVE
    */
  def setAutosave(autoSave: AutoSave): Unit =
    PGProperty.AUTOSAVE.set(properties, autoSave.value())

  /** see PGProperty#CLEANUP_SAVEPOINTS
    *
    * @return
    *   boolean indicating property set
    */
  def getCleanupSavepoints(): Boolean =
    PGProperty.CLEANUP_SAVEPOINTS.getBoolean(properties)

  /** see PGProperty#CLEANUP_SAVEPOINTS
    *
    * @param cleanupSavepoints
    *   will cleanup savepoints after a successful transaction
    */
  def setCleanupSavepoints(cleanupSavepoints: Boolean): Unit =
    PGProperty.CLEANUP_SAVEPOINTS.set(properties, cleanupSavepoints)

  /** @return
    *   boolean indicating property is enabled or not.
    * @see
    *   PGProperty#REWRITE_BATCHED_INSERTS
    */
  def getReWriteBatchedInserts(): Boolean =
    PGProperty.REWRITE_BATCHED_INSERTS.getBoolean(properties)

  /** @param reWrite
    *   boolean value to set the property in the properties collection
    * @see
    *   PGProperty#REWRITE_BATCHED_INSERTS
    */
  def setReWriteBatchedInserts(reWrite: Boolean): Unit =
    PGProperty.REWRITE_BATCHED_INSERTS.set(properties, reWrite)

  /** @return
    *   boolean indicating property is enabled or not.
    * @see
    *   PGProperty#HIDE_UNPRIVILEGED_OBJECTS
    */
  def getHideUnprivilegedObjects(): Boolean =
    PGProperty.HIDE_UNPRIVILEGED_OBJECTS.getBoolean(properties)

  /** @param hideUnprivileged
    *   boolean value to set the property in the properties collection
    * @see
    *   PGProperty#HIDE_UNPRIVILEGED_OBJECTS
    */
  def setHideUnprivilegedObjects(hideUnprivileged: Boolean): Unit =
    PGProperty.HIDE_UNPRIVILEGED_OBJECTS.set(properties, hideUnprivileged)

  def getMaxResultBuffer(): String | Null =
    PGProperty.MAX_RESULT_BUFFER.getOrDefault(properties)

  def setMaxResultBuffer(maxResultBuffer: String | Null): Unit =
    PGProperty.MAX_RESULT_BUFFER.set(properties, maxResultBuffer)

  def getAdaptiveFetch(): Boolean =
    PGProperty.ADAPTIVE_FETCH.getBoolean(properties)

  def setAdaptiveFetch(adaptiveFetch: Boolean): Unit =
    PGProperty.ADAPTIVE_FETCH.set(properties, adaptiveFetch)

  def getAdaptiveFetchMaximum(): Int =
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.getIntNoCheck(properties)

  def setAdaptiveFetchMaximum(adaptiveFetchMaximum: Int): Unit =
    PGProperty.ADAPTIVE_FETCH_MAXIMUM.set(properties, adaptiveFetchMaximum)

  def getAdaptiveFetchMinimum(): Int =
    PGProperty.ADAPTIVE_FETCH_MINIMUM.getIntNoCheck(properties)

  def setAdaptiveFetchMinimum(adaptiveFetchMinimum: Int): Unit =
    PGProperty.ADAPTIVE_FETCH_MINIMUM.set(properties, adaptiveFetchMinimum)

  override def getParentLogger(): Logger =
    Logger.getLogger("org.postgresql")

  def getXmlFactoryFactory(): String =
    castNonNull(PGProperty.XML_FACTORY_FACTORY.getOrDefault(properties))

  def setXmlFactoryFactory(xmlFactoryFactory: String | Null): Unit =
    PGProperty.XML_FACTORY_FACTORY.set(properties, xmlFactoryFactory)

  def getPemKeyAlgorithm(): String | Null =
    PGProperty.PEM_KEY_ALGORITHM.getOrDefault(properties)

  def setPemKeyAlgorithm(algorithm: String): Unit =
    PGProperty.PEM_KEY_ALGORITHM.set(properties, algorithm)

  /*
   * Alias methods below, these are to help with ease-of-use with other database tools / frameworks
   * which expect normal java bean getters / setters to exist for the property names.
   */

  def isSsl(): Boolean =
    getSsl()

  def getSslfactoryarg(): String | Null =
    getSslFactoryArg()

  def setSslfactoryarg(arg: String | Null): Unit =
    setSslFactoryArg(arg)

  def getSslcert(): String | Null =
    getSslCert()

  def setSslcert(file: String | Null): Unit =
    setSslCert(file)

  def getSslmode(): String | Null =
    getSslMode()

  def setSslmode(mode: String | Null): Unit =
    setSslMode(mode)

  def getSslhostnameverifier(): String | Null =
    getSslHostnameVerifier()

  def setSslhostnameverifier(className: String | Null): Unit =
    setSslHostnameVerifier(className)

  def getSslkey(): String | Null =
    getSslKey()

  def setSslkey(file: String | Null): Unit =
    setSslKey(file)

  def getSslrootcert(): String | Null =
    getSslRootCert()

  def setSslrootcert(file: String | Null): Unit =
    setSslRootCert(file)

  def getSslpasswordcallback(): String | Null =
    getSslPasswordCallback()

  def setSslpasswordcallback(className: String | Null): Unit =
    setSslPasswordCallback(className)

  def getSslpassword(): String | Null =
    getSslPassword()

  def setSslpassword(sslpassword: String): Unit =
    setSslPassword(sslpassword)

  def getRecvBufferSize(): Int =
    getReceiveBufferSize()

  def setRecvBufferSize(nbytes: Int): Unit =
    setReceiveBufferSize(nbytes)

  def isAllowEncodingChanges(): Boolean =
    getAllowEncodingChanges()

  def isLogUnclosedConnections(): Boolean =
    getLogUnclosedConnections()

  def isTcpKeepAlive(): Boolean =
    getTcpKeepAlive()

  def isReadOnly(): Boolean =
    getReadOnly()

  def isDisableColumnSanitiser(): Boolean =
    getDisableColumnSanitiser()

  def isLoadBalanceHosts(): Boolean =
    getLoadBalanceHosts()

  def isCleanupSavePoints(): Boolean =
    getCleanupSavepoints()

  def setCleanupSavePoints(cleanupSavepoints: Boolean): Unit =
    setCleanupSavepoints(cleanupSavepoints)

  def isReWriteBatchedInserts(): Boolean =
    getReWriteBatchedInserts()

  def setPemKeyAlgo(algorithm: String): Unit =
    setPemKeyAlgorithm(algorithm)

  def getPemKeyAlgo(): String | Null =
    getPemKeyAlgorithm()

}

object BaseDataSource {

  /** Scala Native: forces this object's initializer (see the class constructor). */
  private[common] def ensureInitialized(): Unit = ()

  private val LOGGER: Logger = Logger.getLogger(classOf[BaseDataSource].getName())

  /*
   * Ensure the driver is loaded as JDBC Driver might be invisible to Java's ServiceLoader.
   * Usually, {@code Class.forName(...)} is not required as {@link DriverManager} detects JDBC drivers
   * via {@code META-INF/services/java.sql.Driver} entries. However there might be cases when the driver
   * is located at the application level classloader, thus it might be required to perform manual
   * registration of the driver.
   */
  // Scala Native: Class.forName does not initialize the class, so the Driver companion is referenced
  // directly; initializing it registers the driver exactly as Class.forName does in pgjdbc. Driver
  // is always linked in, so pgjdbc's ClassNotFoundException branch cannot occur. pgjdbc's body:
  //   try {
  //     Class.forName("org.postgresql.Driver");
  //   } catch (ClassNotFoundException e) {
  //     throw new IllegalStateException(
  //         "BaseDataSource is unable to load org.postgresql.Driver. Please check if you have proper PostgreSQL JDBC Driver jar on the classpath",
  //         e);
  //   }
  Driver.ensureInitialized()

  private def getReferenceProperty(ref: Reference, propertyName: String): String | Null = {
    val addr: RefAddr | Null = ref.get(propertyName)
    if (addr == null) {
      null
    } else {
      addr.getContent().asInstanceOf[String | Null]
    }
  }
}
