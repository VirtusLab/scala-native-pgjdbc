/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.ds.common

import org.postgresql.{Driver, PGProperty}
import org.postgresql.jdbc.{AutoSave, PreferQueryMode}
import org.postgresql.util.{
  ExpressionProperties,
  GT,
  PSQLException,
  PSQLState,
  URLCoder
}

import java.io.{
  ByteArrayInputStream,
  ByteArrayOutputStream,
  IOException,
  ObjectInputStream,
  ObjectOutputStream,
  PrintWriter
}
import java.sql.{Connection, DriverManager, SQLException}
import java.util.{Arrays, Properties}
import java.util.logging.{Level, Logger}
import javax.naming.{
  NamingException,
  RefAddr,
  Reference,
  Referenceable,
  StringRefAddr
}
import javax.sql.CommonDataSource

abstract class BaseDataSource extends CommonDataSource with Referenceable {

  private val LOGGER = Logger.getLogger(classOf[BaseDataSource].getName)

  private var serverNames: Array[String] = Array("localhost")
  private var databaseName: String | Null = ""
  private var user: String | Null = null
  private var password: String | Null = null
  private var portNumbers: Array[Int] = Array(0)
  private var properties = new Properties()

  @throws[SQLException]
  def getConnection(): Connection = getConnection(user, password)

  @throws[SQLException]
  def getConnection(
      user: String | Null,
      password: String | Null
  ): Connection = {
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
          Array[AnyRef](
            getDescription(),
            user.asInstanceOf[AnyRef],
            getUrl(),
            e
          )
        )
        throw e
    }
  }

  override def getLogWriter(): PrintWriter | Null = null
  override def setLogWriter(printWriter: PrintWriter | Null): Unit = {}

  @deprecated("use getServerNames()", "")
  def getServerName(): String = serverNames(0)

  def getServerNames(): Array[String] = serverNames

  @deprecated("use setServerNames(String[])", "")
  def setServerName(serverName: String): Unit = setServerNames(
    Array(serverName)
  )

  def setServerNames(serverNames: Array[String] | Null): Unit = {
    if (serverNames == null || serverNames.isEmpty) {
      this.serverNames = Array("localhost")
    } else {
      val names = serverNames.clone()
      var i = 0
      while (i < names.length) {
        val name = names(i)
        if (name == null || "" == name) names(i) = "localhost"
        i += 1
      }
      this.serverNames = names
    }
  }

  def getDatabaseName(): String | Null = databaseName
  def setDatabaseName(databaseName: String | Null): Unit = this.databaseName =
    databaseName

  def getDescription(): String

  def getUser(): String | Null = user
  def setUser(user: String | Null): Unit = this.user = user

  def getPassword(): String | Null = password
  def setPassword(password: String | Null): Unit = this.password = password

  @deprecated("use getPortNumbers()", "")
  def getPortNumber(): Int = {
    if (portNumbers == null || portNumbers.isEmpty) 0
    else portNumbers(0)
  }

  def getPortNumbers(): Array[Int] = portNumbers

  @deprecated("use setPortNumbers(int[])", "")
  def setPortNumber(portNumber: Int): Unit = setPortNumbers(Array(portNumber))

  def setPortNumbers(portNumbers: Array[Int] | Null): Unit = {
    if (portNumbers == null || portNumbers.isEmpty) {
      this.portNumbers = Array(0)
    } else {
      this.portNumbers = Arrays.copyOf(portNumbers, portNumbers.length)
    }
  }

  def getOptions(): String | Null = PGProperty.OPTIONS.getOrDefault(properties)
  def setOptions(options: String | Null): Unit =
    PGProperty.OPTIONS.set(properties, options)

  override def getLoginTimeout(): Int =
    PGProperty.LOGIN_TIMEOUT.getIntNoCheck(properties)
  override def setLoginTimeout(loginTimeout: Int): Unit =
    PGProperty.LOGIN_TIMEOUT.set(properties, loginTimeout)

  def getConnectTimeout(): Int =
    PGProperty.CONNECT_TIMEOUT.getIntNoCheck(properties)
  def setConnectTimeout(connectTimeout: Int): Unit =
    PGProperty.CONNECT_TIMEOUT.set(properties, connectTimeout)

  def getGssResponseTimeout(): Int =
    PGProperty.GSS_RESPONSE_TIMEOUT.getIntNoCheck(properties)
  def setGssResponseTimeout(gssResponseTimeout: Int): Unit =
    PGProperty.GSS_RESPONSE_TIMEOUT.set(properties, gssResponseTimeout)

  def getSslResponseTimeout(): Int =
    PGProperty.SSL_RESPONSE_TIMEOUT.getIntNoCheck(properties)
  def setSslResponseTimeout(sslResponseTimeout: Int): Unit =
    PGProperty.SSL_RESPONSE_TIMEOUT.set(properties, sslResponseTimeout)

  def getProtocolVersion(): Int = {
    if (!PGProperty.PROTOCOL_VERSION.isPresent(properties)) 0
    else PGProperty.PROTOCOL_VERSION.getIntNoCheck(properties)
  }

  def setProtocolVersion(protocolVersion: Int): Unit = {
    if (protocolVersion == 0) PGProperty.PROTOCOL_VERSION.set(properties, null)
    else PGProperty.PROTOCOL_VERSION.set(properties, protocolVersion)
  }

  def getQuoteReturningIdentifiers(): Boolean =
    PGProperty.QUOTE_RETURNING_IDENTIFIERS.getBoolean(properties)
  def setQuoteReturningIdentifiers(quoteIdentifiers: Boolean): Unit =
    PGProperty.QUOTE_RETURNING_IDENTIFIERS.set(properties, quoteIdentifiers)

  def getReceiveBufferSize(): Int =
    PGProperty.RECEIVE_BUFFER_SIZE.getIntNoCheck(properties)
  def setReceiveBufferSize(nbytes: Int): Unit =
    PGProperty.RECEIVE_BUFFER_SIZE.set(properties, nbytes)

  def getSendBufferSize(): Int =
    PGProperty.SEND_BUFFER_SIZE.getIntNoCheck(properties)
  def setSendBufferSize(nbytes: Int): Unit =
    PGProperty.SEND_BUFFER_SIZE.set(properties, nbytes)

  def getMaxSendBufferSize(): Int =
    PGProperty.MAX_SEND_BUFFER_SIZE.getIntNoCheck(properties)
  def setMaxSendBufferSize(nbytes: Int): Unit =
    PGProperty.MAX_SEND_BUFFER_SIZE.set(properties, nbytes)

  def setPrepareThreshold(count: Int): Unit =
    PGProperty.PREPARE_THRESHOLD.set(properties, count)
  def getPrepareThreshold(): Int =
    PGProperty.PREPARE_THRESHOLD.getIntNoCheck(properties)

  def getPreparedStatementCacheQueries(): Int =
    PGProperty.PREPARED_STATEMENT_CACHE_QUERIES.getIntNoCheck(properties)
  def setPreparedStatementCacheQueries(cacheSize: Int): Unit =
    PGProperty.PREPARED_STATEMENT_CACHE_QUERIES.set(properties, cacheSize)

  def getPreparedStatementCacheSizeMiB(): Int =
    PGProperty.PREPARED_STATEMENT_CACHE_SIZE_MIB.getIntNoCheck(properties)
  def setPreparedStatementCacheSizeMiB(cacheSize: Int): Unit =
    PGProperty.PREPARED_STATEMENT_CACHE_SIZE_MIB.set(properties, cacheSize)

  def getDatabaseMetadataCacheFields(): Int =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS.getIntNoCheck(properties)
  def setDatabaseMetadataCacheFields(cacheSize: Int): Unit =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS.set(properties, cacheSize)

  def getDatabaseMetadataCacheFieldsMiB(): Int =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS_MIB.getIntNoCheck(properties)
  def setDatabaseMetadataCacheFieldsMiB(cacheSize: Int): Unit =
    PGProperty.DATABASE_METADATA_CACHE_FIELDS_MIB.set(properties, cacheSize)

  def setDefaultRowFetchSize(fetchSize: Int): Unit =
    PGProperty.DEFAULT_ROW_FETCH_SIZE.set(properties, fetchSize)
  def getDefaultRowFetchSize(): Int =
    PGProperty.DEFAULT_ROW_FETCH_SIZE.getIntNoCheck(properties)

  def setQueryTimeout(seconds: Int): Unit =
    PGProperty.QUERY_TIMEOUT.set(properties, seconds)
  def getQueryTimeout(): Int =
    PGProperty.QUERY_TIMEOUT.getIntNoCheck(properties)

  def setUnknownLength(unknownLength: Int): Unit =
    PGProperty.UNKNOWN_LENGTH.set(properties, unknownLength)
  def getUnknownLength(): Int =
    PGProperty.UNKNOWN_LENGTH.getIntNoCheck(properties)

  def setSocketTimeout(seconds: Int): Unit =
    PGProperty.SOCKET_TIMEOUT.set(properties, seconds)
  def getSocketTimeout(): Int =
    PGProperty.SOCKET_TIMEOUT.getIntNoCheck(properties)

  def setCancelSignalTimeout(seconds: Int): Unit =
    PGProperty.CANCEL_SIGNAL_TIMEOUT.set(properties, seconds)
  def getCancelSignalTimeout(): Int =
    PGProperty.CANCEL_SIGNAL_TIMEOUT.getIntNoCheck(properties)

  def setSsl(enabled: Boolean): Unit =
    if (enabled) PGProperty.SSL.set(properties, true)
    else PGProperty.SSL.set(properties, false)

  def getSsl(): Boolean =
    PGProperty.SSL.getBoolean(properties) || "" == PGProperty.SSL.getOrDefault(
      properties
    )

  def setSslfactory(classname: String): Unit =
    PGProperty.SSL_FACTORY.set(properties, classname)
  def getSslfactory(): String | Null =
    PGProperty.SSL_FACTORY.getOrDefault(properties)

  def getSslMode(): String | Null = PGProperty.SSL_MODE.getOrDefault(properties)
  def setSslMode(mode: String | Null): Unit =
    PGProperty.SSL_MODE.set(properties, mode)

  @deprecated("", "")
  def getSslFactoryArg(): String | Null =
    PGProperty.SSL_FACTORY_ARG.getOrDefault(properties)
  @deprecated("", "")
  def setSslFactoryArg(arg: String | Null): Unit =
    PGProperty.SSL_FACTORY_ARG.set(properties, arg)

  def getSslHostnameVerifier(): String | Null =
    PGProperty.SSL_HOSTNAME_VERIFIER.getOrDefault(properties)
  def setSslHostnameVerifier(className: String | Null): Unit =
    PGProperty.SSL_HOSTNAME_VERIFIER.set(properties, className)

  def getSslCert(): String | Null = PGProperty.SSL_CERT.getOrDefault(properties)
  def setSslCert(file: String | Null): Unit =
    PGProperty.SSL_CERT.set(properties, file)

  def getSslKey(): String | Null = PGProperty.SSL_KEY.getOrDefault(properties)
  def setSslKey(file: String | Null): Unit =
    PGProperty.SSL_KEY.set(properties, file)

  def getSslRootCert(): String | Null =
    PGProperty.SSL_ROOT_CERT.getOrDefault(properties)
  def setSslRootCert(file: String | Null): Unit =
    PGProperty.SSL_ROOT_CERT.set(properties, file)

  def setSslNegotiation(sslNegotiation: String | Null): Unit =
    PGProperty.SSL_NEGOTIATION.set(properties, sslNegotiation)
  def getSslNegotiation(): String =
    PGProperty.SSL_NEGOTIATION.getOrDefault(properties).nn

  def getSslPassword(): String | Null =
    PGProperty.SSL_PASSWORD.getOrDefault(properties)
  def setSslPassword(password: String | Null): Unit =
    PGProperty.SSL_PASSWORD.set(properties, password)

  def getSslPasswordCallback(): String | Null =
    PGProperty.SSL_PASSWORD_CALLBACK.getOrDefault(properties)
  def setSslPasswordCallback(className: String | Null): Unit =
    PGProperty.SSL_PASSWORD_CALLBACK.set(properties, className)

  def setApplicationName(applicationName: String | Null): Unit =
    PGProperty.APPLICATION_NAME.set(properties, applicationName)
  def getApplicationName(): String =
    PGProperty.APPLICATION_NAME.getOrDefault(properties).nn

  def setTargetServerType(targetServerType: String | Null): Unit =
    PGProperty.TARGET_SERVER_TYPE.set(properties, targetServerType)
  def getTargetServerType(): String =
    PGProperty.TARGET_SERVER_TYPE.getOrDefault(properties).nn

  def setLoadBalanceHosts(loadBalanceHosts: Boolean): Unit =
    PGProperty.LOAD_BALANCE_HOSTS.set(properties, loadBalanceHosts)
  def getLoadBalanceHosts(): Boolean =
    PGProperty.LOAD_BALANCE_HOSTS.isPresent(properties)

  def setHostRecheckSeconds(hostRecheckSeconds: Int): Unit =
    PGProperty.HOST_RECHECK_SECONDS.set(properties, hostRecheckSeconds)
  def getHostRecheckSeconds(): Int =
    PGProperty.HOST_RECHECK_SECONDS.getIntNoCheck(properties)

  def setTcpKeepAlive(enabled: Boolean): Unit =
    PGProperty.TCP_KEEP_ALIVE.set(properties, enabled)
  def getTcpKeepAlive(): Boolean =
    PGProperty.TCP_KEEP_ALIVE.getBoolean(properties)

  def setTcpNoDelay(enabled: Boolean): Unit =
    PGProperty.TCP_NO_DELAY.set(properties, enabled)
  def getTcpNoDelay(): Boolean = PGProperty.TCP_NO_DELAY.getBoolean(properties)

  def setBinaryTransfer(enabled: Boolean): Unit =
    PGProperty.BINARY_TRANSFER.set(properties, enabled)
  def getBinaryTransfer(): Boolean =
    PGProperty.BINARY_TRANSFER.getBoolean(properties)

  def setBinaryTransferEnable(oidList: String | Null): Unit =
    PGProperty.BINARY_TRANSFER_ENABLE.set(properties, oidList)
  def getBinaryTransferEnable(): String =
    PGProperty.BINARY_TRANSFER_ENABLE.getOrDefault(properties).nn

  def setBinaryTransferDisable(oidList: String | Null): Unit =
    PGProperty.BINARY_TRANSFER_DISABLE.set(properties, oidList)
  def getBinaryTransferDisable(): String =
    PGProperty.BINARY_TRANSFER_DISABLE.getOrDefault(properties).nn

  def getStringType(): String | Null =
    PGProperty.STRING_TYPE.getOrDefault(properties)
  def setStringType(stringType: String | Null): Unit =
    PGProperty.STRING_TYPE.set(properties, stringType)

  def isColumnSanitiserDisabled(): Boolean =
    PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(properties)
  def getDisableColumnSanitiser(): Boolean =
    PGProperty.DISABLE_COLUMN_SANITISER.getBoolean(properties)
  def setDisableColumnSanitiser(disableColumnSanitiser: Boolean): Unit =
    PGProperty.DISABLE_COLUMN_SANITISER.set(properties, disableColumnSanitiser)

  def getConvertBooleanToNumeric(): Boolean =
    PGProperty.CONVERT_BOOLEAN_TO_NUMERIC.getBoolean(properties)
  def setConvertBooleanToNumeric(convertBooleanToNumeric: Boolean): Unit =
    PGProperty.CONVERT_BOOLEAN_TO_NUMERIC.set(
      properties,
      convertBooleanToNumeric
    )

  def getCurrentSchema(): String | Null =
    PGProperty.CURRENT_SCHEMA.getOrDefault(properties)
  def setCurrentSchema(currentSchema: String | Null): Unit =
    PGProperty.CURRENT_SCHEMA.set(properties, currentSchema)

  def getReadOnly(): Boolean = PGProperty.READ_ONLY.getBoolean(properties)
  def setReadOnly(readOnly: Boolean): Unit =
    PGProperty.READ_ONLY.set(properties, readOnly)

  def getReadOnlyMode(): String =
    PGProperty.READ_ONLY_MODE.getOrDefault(properties).nn
  def setReadOnlyMode(mode: String | Null): Unit =
    PGProperty.READ_ONLY_MODE.set(properties, mode)

  def getLogUnclosedConnections(): Boolean =
    PGProperty.LOG_UNCLOSED_CONNECTIONS.getBoolean(properties)
  def setLogUnclosedConnections(enabled: Boolean): Unit =
    PGProperty.LOG_UNCLOSED_CONNECTIONS.set(properties, enabled)

  def getLogServerErrorDetail(): Boolean =
    PGProperty.LOG_SERVER_ERROR_DETAIL.getBoolean(properties)
  def setLogServerErrorDetail(enabled: Boolean): Unit =
    PGProperty.LOG_SERVER_ERROR_DETAIL.set(properties, enabled)

  def getAssumeMinServerVersion(): String | Null =
    PGProperty.ASSUME_MIN_SERVER_VERSION.getOrDefault(properties)
  def setAssumeMinServerVersion(minVersion: String | Null): Unit =
    PGProperty.ASSUME_MIN_SERVER_VERSION.set(properties, minVersion)

  @deprecated("", "")
  def getGroupStartupParameters(): Boolean =
    PGProperty.GROUP_STARTUP_PARAMETERS.getBoolean(properties)
  @deprecated("", "")
  def setGroupStartupParameters(groupStartupParameters: Boolean): Unit =
    PGProperty.GROUP_STARTUP_PARAMETERS.set(properties, groupStartupParameters)

  def getJaasApplicationName(): String | Null =
    PGProperty.JAAS_APPLICATION_NAME.getOrDefault(properties)
  def setJaasApplicationName(name: String | Null): Unit =
    PGProperty.JAAS_APPLICATION_NAME.set(properties, name)

  def getJaasLogin(): Boolean = PGProperty.JAAS_LOGIN.getBoolean(properties)
  def setJaasLogin(doLogin: Boolean): Unit =
    PGProperty.JAAS_LOGIN.set(properties, doLogin)

  def getGssUseDefaultCreds(): Boolean =
    PGProperty.GSS_USE_DEFAULT_CREDS.getBoolean(properties)
  def setGssUseDefaultCreds(gssUseDefaultCreds: Boolean): Unit =
    PGProperty.GSS_USE_DEFAULT_CREDS.set(properties, gssUseDefaultCreds)

  def getKerberosServerName(): String | Null =
    PGProperty.KERBEROS_SERVER_NAME.getOrDefault(properties)
  def setKerberosServerName(serverName: String | Null): Unit =
    PGProperty.KERBEROS_SERVER_NAME.set(properties, serverName)

  def getUseSpNego(): Boolean = PGProperty.USE_SPNEGO.getBoolean(properties)
  def setUseSpNego(use: Boolean): Unit =
    PGProperty.USE_SPNEGO.set(properties, use)

  def getGssLib(): String | Null = PGProperty.GSS_LIB.getOrDefault(properties)
  def setGssLib(lib: String | Null): Unit =
    PGProperty.GSS_LIB.set(properties, lib)

  def getGssEncMode(): String =
    PGProperty.GSS_ENC_MODE.getOrDefault(properties).nn
  def setGssEncMode(mode: String | Null): Unit =
    PGProperty.GSS_ENC_MODE.set(properties, mode)

  def getSspiServiceClass(): String | Null =
    PGProperty.SSPI_SERVICE_CLASS.getOrDefault(properties)
  def setSspiServiceClass(serviceClass: String | Null): Unit =
    PGProperty.SSPI_SERVICE_CLASS.set(properties, serviceClass)

  def getAllowEncodingChanges(): Boolean =
    PGProperty.ALLOW_ENCODING_CHANGES.getBoolean(properties)
  def setAllowEncodingChanges(allow: Boolean): Unit =
    PGProperty.ALLOW_ENCODING_CHANGES.set(properties, allow)

  def getSocketFactory(): String | Null =
    PGProperty.SOCKET_FACTORY.getOrDefault(properties)
  def setSocketFactory(socketFactoryClassName: String | Null): Unit =
    PGProperty.SOCKET_FACTORY.set(properties, socketFactoryClassName)

  @deprecated("", "")
  def getSocketFactoryArg(): String | Null =
    PGProperty.SOCKET_FACTORY_ARG.getOrDefault(properties)
  @deprecated("", "")
  def setSocketFactoryArg(socketFactoryArg: String | Null): Unit =
    PGProperty.SOCKET_FACTORY_ARG.set(properties, socketFactoryArg)

  def setReplication(replication: String | Null): Unit =
    PGProperty.REPLICATION.set(properties, replication)

  def getEscapeSyntaxCallMode(): String =
    PGProperty.ESCAPE_SYNTAX_CALL_MODE.getOrDefault(properties).nn
  def setEscapeSyntaxCallMode(callMode: String | Null): Unit =
    PGProperty.ESCAPE_SYNTAX_CALL_MODE.set(properties, callMode)

  def getReplication(): String | Null =
    PGProperty.REPLICATION.getOrDefault(properties)

  def getLocalSocketAddress(): String | Null =
    PGProperty.LOCAL_SOCKET_ADDRESS.getOrDefault(properties)
  def setLocalSocketAddress(localSocketAddress: String): Unit =
    PGProperty.LOCAL_SOCKET_ADDRESS.set(properties, localSocketAddress)

  @deprecated("Configure via java.util.logging", "")
  def getLoggerLevel(): String | Null =
    PGProperty.LOGGER_LEVEL.getOrDefault(properties)
  @deprecated("Configure via java.util.logging", "")
  def setLoggerLevel(loggerLevel: String | Null): Unit =
    PGProperty.LOGGER_LEVEL.set(properties, loggerLevel)

  @deprecated("Configure via java.util.logging", "")
  def getLoggerFile(): String | Null = {
    val exprProps = new ExpressionProperties(properties, System.getProperties())
    PGProperty.LOGGER_FILE.getOrDefault(exprProps)
  }
  @deprecated("Configure via java.util.logging", "")
  def setLoggerFile(loggerFile: String | Null): Unit =
    PGProperty.LOGGER_FILE.set(properties, loggerFile)

  def getChannelBinding(): String | Null =
    PGProperty.CHANNEL_BINDING.getOrDefault(properties)
  def setChannelBinding(channelBinding: String | Null): Unit =
    PGProperty.CHANNEL_BINDING.set(properties, channelBinding)

  def getUrl(): String = {
    val url = new StringBuilder(100)
    url.append("jdbc:postgresql://")
    var i = 0
    while (i < serverNames.length) {
      if (i > 0) url.append(",")
      url.append(serverNames(i))
      if (portNumbers != null) {
        if (serverNames.length != portNumbers.length) {
          throw new IllegalArgumentException(
            s"Invalid argument: number of port ${Arrays.toString(portNumbers)} entries must equal number of serverNames ${Arrays.toString(serverNames.asInstanceOf[Array[AnyRef]])}"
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
      url.append(URLCoder.encode(databaseName.nn))
    }

    val query = new StringBuilder(100)
    for (property <- PGProperty.values) {
      if (property.isPresent(properties)) {
        if (query.length != 0) query.append("&")
        query.append(property.getName())
        query.append("=")
        val value = property.getOrDefault(properties).nn
        query.append(URLCoder.encode(value))
      }
    }

    if (query.length > 0) {
      url.append("?")
      url.append(query)
    }

    url.toString()
  }

  def getURL(): String = getUrl()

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

  def setURL(url: String): Unit = setUrl(url)

  def getAuthenticationPluginClassName(): String | Null =
    PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.getOrDefault(properties)
  def setAuthenticationPluginClassName(className: String): Unit =
    PGProperty.AUTHENTICATION_PLUGIN_CLASS_NAME.set(properties, className)

  @throws[SQLException]
  def getProperty(name: String): String | Null = {
    val pgProperty = PGProperty.forName(name)
    if (pgProperty != null) getProperty(pgProperty)
    else
      throw new PSQLException(
        GT.tr("Unsupported property name: {0}", name.asInstanceOf[AnyRef]),
        PSQLState.INVALID_PARAMETER_VALUE
      )
  }

  @throws[SQLException]
  def setProperty(name: String, value: String | Null): Unit = {
    val pgProperty = PGProperty.forName(name)
    if (pgProperty != null) setProperty(pgProperty, value)
    else
      throw new PSQLException(
        GT.tr("Unsupported property name: {0}", name.asInstanceOf[AnyRef]),
        PSQLState.INVALID_PARAMETER_VALUE
      )
  }

  def getProperty(property: PGProperty): String | Null =
    property.getOrDefault(properties)

  def setProperty(property: PGProperty, value: String | Null): Unit = {
    if (value == null) return
    property match {
      case PGProperty.PG_HOST => setServerNames(value.split(","))
      case PGProperty.PG_PORT =>
        val ps = value.split(",")
        val ports = new Array[Int](ps.length)
        var i = 0
        while (i < ps.length) {
          try { ports(i) = Integer.parseInt(ps(i)) }
          catch { case _: NumberFormatException => ports(i) = 0 }
          i += 1
        }
        setPortNumbers(ports)
      case PGProperty.PG_DBNAME => setDatabaseName(value)
      case PGProperty.USER      => setUser(value)
      case PGProperty.PASSWORD  => setPassword(value)
      case _ => properties.setProperty(property.getName(), value)
    }
  }

  protected def createReference(): Reference =
    new Reference(
      getClass().getName(),
      classOf[PGObjectFactory].getName(),
      null
    )

  @throws[NamingException]
  override def getReference(): Reference = {
    val ref = createReference()
    val serverString = new StringBuilder()
    var i = 0
    while (i < serverNames.length) {
      if (i > 0) serverString.append(",")
      serverString.append(serverNames(i))
      i += 1
    }
    ref.add(new StringRefAddr("serverName", serverString.toString()))

    val portString = new StringBuilder()
    i = 0
    while (i < portNumbers.length) {
      if (i > 0) portString.append(",")
      portString.append(portNumbers(i).toString)
      i += 1
    }
    ref.add(new StringRefAddr("portNumber", portString.toString()))
    ref.add(
      new StringRefAddr(
        "databaseName",
        databaseName.asInstanceOf[String | Null]
      )
    )
    if (user != null) ref.add(new StringRefAddr("user", user))
    if (password != null) ref.add(new StringRefAddr("password", password))

    for (property <- PGProperty.values) {
      if (property.isPresent(properties)) {
        val value = property.getOrDefault(properties).nn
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
        try { ports(i) = Integer.parseInt(ps(i)) }
        catch { case _: NumberFormatException => ports(i) = 0 }
        i += 1
      }
      setPortNumbers(ports)
    } else {
      setPortNumbers(null)
    }
    val serverName = getReferenceProperty(ref, "serverName").nn
    setServerNames(serverName.split(","))

    for (property <- PGProperty.values) {
      setProperty(property, getReferenceProperty(ref, property.getName()))
    }
  }

  private def getReferenceProperty(
      ref: Reference,
      propertyName: String
  ): String | Null = {
    val addr = ref.get(propertyName)
    if (addr == null) null
    else addr.getContent().asInstanceOf[String | Null]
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

  @throws[IOException]
  @throws[ClassNotFoundException]
  def initializeFrom(source: BaseDataSource): Unit = {
    val baos = new ByteArrayOutputStream()
    val oos = new ObjectOutputStream(baos)
    source.writeBaseObject(oos)
    oos.close()
    val bais = new ByteArrayInputStream(baos.toByteArray())
    val ois = new ObjectInputStream(bais)
    readBaseObject(ois)
  }

  def getPreferQueryMode(): PreferQueryMode =
    PreferQueryMode.of(PGProperty.PREFER_QUERY_MODE.getOrDefault(properties).nn)

  def setPreferQueryMode(preferQueryMode: PreferQueryMode): Unit =
    PGProperty.PREFER_QUERY_MODE.set(properties, preferQueryMode.value())

  def getAutosave(): AutoSave =
    AutoSave.of(PGProperty.AUTOSAVE.getOrDefault(properties).nn)

  def setAutosave(autoSave: AutoSave): Unit =
    PGProperty.AUTOSAVE.set(properties, autoSave.value())

  def getCleanupSavepoints(): Boolean =
    PGProperty.CLEANUP_SAVEPOINTS.getBoolean(properties)
  def setCleanupSavepoints(cleanupSavepoints: Boolean): Unit =
    PGProperty.CLEANUP_SAVEPOINTS.set(properties, cleanupSavepoints)

  def getReWriteBatchedInserts(): Boolean =
    PGProperty.REWRITE_BATCHED_INSERTS.getBoolean(properties)
  def setReWriteBatchedInserts(reWrite: Boolean): Unit =
    PGProperty.REWRITE_BATCHED_INSERTS.set(properties, reWrite)

  def getHideUnprivilegedObjects(): Boolean =
    PGProperty.HIDE_UNPRIVILEGED_OBJECTS.getBoolean(properties)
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

  override def getParentLogger(): Logger = Logger.getLogger("org.postgresql")

  def getXmlFactoryFactory(): String =
    PGProperty.XML_FACTORY_FACTORY.getOrDefault(properties).nn
  def setXmlFactoryFactory(xmlFactoryFactory: String | Null): Unit =
    PGProperty.XML_FACTORY_FACTORY.set(properties, xmlFactoryFactory)

  def getPemKeyAlgorithm(): String | Null =
    PGProperty.PEM_KEY_ALGORITHM.getOrDefault(properties)
  def setPemKeyAlgorithm(algorithm: String): Unit =
    PGProperty.PEM_KEY_ALGORITHM.set(properties, algorithm)

  // Alias methods
  def isSsl(): Boolean = getSsl()
  def getSslfactoryarg(): String | Null = getSslFactoryArg()
  def setSslfactoryarg(arg: String | Null): Unit = setSslFactoryArg(arg)
  def getSslcert(): String | Null = getSslCert()
  def setSslcert(file: String | Null): Unit = setSslCert(file)
  def getSslmode(): String | Null = getSslMode()
  def setSslmode(mode: String | Null): Unit = setSslMode(mode)
  def getSslhostnameverifier(): String | Null = getSslHostnameVerifier()
  def setSslhostnameverifier(className: String | Null): Unit =
    setSslHostnameVerifier(className)
  def getSslkey(): String | Null = getSslKey()
  def setSslkey(file: String | Null): Unit = setSslKey(file)
  def getSslrootcert(): String | Null = getSslRootCert()
  def setSslrootcert(file: String | Null): Unit = setSslRootCert(file)
  def getSslpasswordcallback(): String | Null = getSslPasswordCallback()
  def setSslpasswordcallback(className: String | Null): Unit =
    setSslPasswordCallback(className)
  def getSslpassword(): String | Null = getSslPassword()
  def setSslpassword(sslpassword: String): Unit = setSslPassword(sslpassword)
  def getRecvBufferSize(): Int = getReceiveBufferSize()
  def setRecvBufferSize(nbytes: Int): Unit = setReceiveBufferSize(nbytes)
  def isAllowEncodingChanges(): Boolean = getAllowEncodingChanges()
  def isLogUnclosedConnections(): Boolean = getLogUnclosedConnections()
  def isTcpKeepAlive(): Boolean = getTcpKeepAlive()
  def isReadOnly(): Boolean = getReadOnly()
  def isDisableColumnSanitiser(): Boolean = getDisableColumnSanitiser()
  def isLoadBalanceHosts(): Boolean = getLoadBalanceHosts()
}
