/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql

import org.postgresql.util.DriverInfo
import org.postgresql.util.GT
import org.postgresql.util.PSQLException
import org.postgresql.util.PSQLState

import java.sql.DriverPropertyInfo
import java.util.Properties

/** All connection parameters that can be either set in JDBC URL, in Driver
  * properties or in datasource setters.
  */
enum PGProperty(
    private val _name: String,
    private val _defaultValue: String | Null,
    private val _description: String,
    private val _required: Boolean = false,
    private val _choices: Array[String] | Null = null
) extends java.lang.Enum[PGProperty] {

  case ADAPTIVE_FETCH
      extends PGProperty(
        "adaptiveFetch",
        "false",
        "Specifies if number of rows fetched in ResultSet should be adaptive to maxResultBuffer and max row size."
      )

  case ADAPTIVE_FETCH_MAXIMUM
      extends PGProperty(
        "adaptiveFetchMaximum",
        "-1",
        "Specifies maximum number of rows used by adaptive fetch."
      )

  case ADAPTIVE_FETCH_MINIMUM
      extends PGProperty(
        "adaptiveFetchMinimum",
        "0",
        "Specifies minimum number of rows used by adaptive fetch."
      )

  case ALLOW_ENCODING_CHANGES
      extends PGProperty(
        "allowEncodingChanges",
        "false",
        "Allow for changes in client_encoding"
      )

  case APPLICATION_NAME
      extends PGProperty(
        "ApplicationName",
        DriverInfo.DRIVER_NAME,
        "Name of the Application (backend >= 9.0)"
      )

  case ASSUME_MIN_SERVER_VERSION
      extends PGProperty(
        "assumeMinServerVersion",
        null,
        "Assume the server is at least that version"
      )

  case AUTHENTICATION_PLUGIN_CLASS_NAME
      extends PGProperty(
        "authenticationPluginClassName",
        null,
        "Name of class which implements AuthenticationPlugin"
      )

  case AUTOSAVE
      extends PGProperty(
        "autosave",
        "never",
        "Specifies what the driver should do if a query fails. In autosave=always mode, JDBC driver sets a savepoint before each query, "
          + "and rolls back to that savepoint in case of failure. In autosave=never mode (default), no savepoint dance is made ever. "
          + "In autosave=conservative mode, safepoint is set for each query, however the rollback is done only for rare cases"
          + " like 'cached statement cannot change return type' or 'statement XXX is not valid' so JDBC driver rollsback and retries",
        false,
        Array("always", "never", "conservative")
      )

  case BINARY_TRANSFER
      extends PGProperty(
        "binaryTransfer",
        "true",
        "Enable binary transfer for supported built-in types if possible. "
          + "Setting this to false disables any binary transfer unless it's individually activated "
          + "for each type with `binaryTransferEnable`."
      )

  case BINARY_TRANSFER_DISABLE
      extends PGProperty(
        "binaryTransferDisable",
        "",
        "Comma separated list of types to disable binary transfer. Either OID numbers or names. "
          + "Overrides values in the driver default set and values set with binaryTransferEnable."
      )

  case BINARY_TRANSFER_ENABLE
      extends PGProperty(
        "binaryTransferEnable",
        "",
        "Comma separated list of types to enable binary transfer. Either OID numbers or names."
      )

  case CANCEL_SIGNAL_TIMEOUT
      extends PGProperty(
        "cancelSignalTimeout",
        "10",
        "The timeout that is used for sending cancel command."
      )

  case CHANNEL_BINDING
      extends PGProperty(
        "channelBinding",
        "prefer",
        "This option controls the client's use of channel binding.",
        false,
        Array("disable", "prefer", "require")
      )

  case CLEANUP_SAVEPOINTS
      extends PGProperty(
        "cleanupSavepoints",
        "false",
        "Determine whether SAVEPOINTS used in AUTOSAVE will be released per query or not",
        false,
        Array("true", "false")
      )

  case CONNECT_TIMEOUT
      extends PGProperty(
        "connectTimeout",
        "10",
        "The timeout value in seconds used for socket connect operations."
      )

  case CONVERT_BOOLEAN_TO_NUMERIC
      extends PGProperty(
        "convertBooleanToNumeric",
        "false",
        "Enable automatic conversion of PostgreSQL boolean values ('t'/'f') to numeric types (1/0)"
      )

  case CURRENT_SCHEMA
      extends PGProperty(
        "currentSchema",
        null,
        "Specify the schema (or several schema separated by commas) to be set in the search-path"
      )

  case DATABASE_METADATA_CACHE_FIELDS
      extends PGProperty(
        "databaseMetadataCacheFields",
        "65536",
        "Specifies the maximum number of fields to be cached per connection. A value of {@code 0} disables the cache."
      )

  case DATABASE_METADATA_CACHE_FIELDS_MIB
      extends PGProperty(
        "databaseMetadataCacheFieldsMiB",
        "5",
        "Specifies the maximum size (in megabytes) of fields to be cached per connection. A value of {@code 0} disables the cache."
      )

  case DEFAULT_ROW_FETCH_SIZE
      extends PGProperty(
        "defaultRowFetchSize",
        "0",
        "Positive number of rows that should be fetched from the database when more rows are needed for ResultSet by each fetch iteration"
      )

  case DISABLE_COLUMN_SANITISER
      extends PGProperty(
        "disableColumnSanitiser",
        "false",
        "Enable optimization that disables column name sanitiser"
      )

  case ESCAPE_SYNTAX_CALL_MODE
      extends PGProperty(
        "escapeSyntaxCallMode",
        "select",
        "Specifies how the driver transforms JDBC escape call syntax into underlying SQL, for invoking procedures or functions. (backend >= 11)"
          + "In escapeSyntaxCallMode=select mode (the default), the driver always uses a SELECT statement (allowing function invocation only)."
          + "In escapeSyntaxCallMode=callIfNoReturn mode, the driver uses a CALL statement (allowing procedure invocation) if there is no return parameter specified, otherwise the driver uses a SELECT statement."
          + "In escapeSyntaxCallMode=call mode, the driver always uses a CALL statement (allowing procedure invocation only).",
        false,
        Array("select", "callIfNoReturn", "call")
      )

  @deprecated(
    "since we can send the startup parameters as a multistatement transaction"
  ) case GROUP_STARTUP_PARAMETERS
      extends PGProperty(
        "groupStartupParameters",
        "false",
        "This is important in pool-by-transaction scenarios in order to make sure that all "
          + "the statements reaches the same connection that is being initialized."
      )

  case GSS_ENC_MODE
      extends PGProperty(
        "gssEncMode",
        "allow",
        "Force Encoded GSS Mode",
        false,
        Array("disable", "allow", "prefer", "require")
      )

  case GSS_LIB
      extends PGProperty(
        "gsslib",
        "auto",
        "Force SSSPI or GSSAPI",
        false,
        Array("auto", "sspi", "gssapi")
      )

  case GSS_RESPONSE_TIMEOUT
      extends PGProperty(
        "gssResponseTimeout",
        "5000",
        "Time in milliseconds we wait for a response from the server after requesting a GSS upgrade"
      )

  case GSS_USE_DEFAULT_CREDS
      extends PGProperty(
        "gssUseDefaultCreds",
        "false",
        "Use the default GSS credentials the process already has, rather than a JAAS login"
      )

  case HIDE_UNPRIVILEGED_OBJECTS
      extends PGProperty(
        "hideUnprivilegedObjects",
        "false",
        "Enable hiding of database objects for which the current user has no privileges granted from the DatabaseMetaData"
      )

  case HOST_RECHECK_SECONDS
      extends PGProperty(
        "hostRecheckSeconds",
        "10",
        "Specifies period (seconds) after which the host status is checked again in case it has changed"
      )

  case JAAS_APPLICATION_NAME
      extends PGProperty(
        "jaasApplicationName",
        "pgjdbc",
        "Specifies the name of the JAAS system or application login configuration."
      )

  case JAAS_LOGIN
      extends PGProperty(
        "jaasLogin",
        "true",
        "Login with JAAS before doing GSSAPI authentication"
      )

  case KERBEROS_SERVER_NAME
      extends PGProperty(
        "kerberosServerName",
        null,
        "The Kerberos service name to use when authenticating with GSSAPI."
      )

  case LOAD_BALANCE_HOSTS
      extends PGProperty(
        "loadBalanceHosts",
        "false",
        "If disabled hosts are connected in the given order. If enabled hosts are chosen randomly from the set of suitable candidates"
      )

  case LOCAL_SOCKET_ADDRESS
      extends PGProperty(
        "localSocketAddress",
        null,
        "Local Socket address, if set bind the client side of the socket to this address"
      )

  @deprecated("Logging is configured via java.util.logging.") case LOGGER_FILE
      extends PGProperty(
        "loggerFile",
        null,
        "File name output of the Logger"
      )

  @deprecated("Logging is configured via java.util.logging.") case LOGGER_LEVEL
      extends PGProperty(
        "loggerLevel",
        null,
        "Logger level of the driver",
        false,
        Array("OFF", "DEBUG", "TRACE")
      )

  case LOGIN_TIMEOUT
      extends PGProperty(
        "loginTimeout",
        "0",
        "Specify how long in seconds to wait for establishment of a database connection."
      )

  case LOG_SERVER_ERROR_DETAIL
      extends PGProperty(
        "logServerErrorDetail",
        "true",
        "Include full server error detail in exception messages. If disabled then only the error itself will be included."
      )

  case LOG_UNCLOSED_CONNECTIONS
      extends PGProperty(
        "logUnclosedConnections",
        "false",
        "When connections that are not explicitly closed are garbage collected, log the stacktrace from the opening of the connection to trace the leak source"
      )

  case MAX_RESULT_BUFFER
      extends PGProperty(
        "maxResultBuffer",
        null,
        "Specifies size of buffer during fetching result set. Can be specified as specified size or percent of heap memory."
      )

  case MAX_SEND_BUFFER_SIZE
      extends PGProperty(
        "maxSendBufferSize",
        "8192",
        "Maximum amount of bytes buffered before sending to the backend"
      )

  case OPTIONS
      extends PGProperty(
        "options",
        null,
        "Specify 'options' connection initialization parameter."
      )

  case PASSWORD
      extends PGProperty(
        "password",
        null,
        "Password to use when authenticating.",
        false
      )

  case PEM_KEY_ALGORITHM
      extends PGProperty(
        "pemKeyAlgorithm",
        "RSA",
        "Algorithm of the PEM key"
      )

  case PG_DBNAME
      extends PGProperty(
        "PGDBNAME",
        null,
        "Database name to connect to (may be specified directly in the JDBC URL)",
        true
      )

  case PG_HOST
      extends PGProperty(
        "PGHOST",
        "localhost",
        "Hostname of the PostgreSQL server (may be specified directly in the JDBC URL)",
        false
      )

  case PG_PORT
      extends PGProperty(
        "PGPORT",
        "5432",
        "Port of the PostgreSQL server (may be specified directly in the JDBC URL)"
      )

  case PREFER_QUERY_MODE
      extends PGProperty(
        "preferQueryMode",
        "extended",
        "Specifies which mode is used to execute queries to database: simple means ('Q' execute, no parse, no bind, text mode only), "
          + "extended means always use bind/execute messages, extendedForPrepared means extended for prepared statements only, "
          + "extendedCacheEverything means use extended protocol and try cache every statement (including Statement.execute(String sql)) in a query cache.",
        false,
        Array(
          "extended",
          "extendedForPrepared",
          "extendedCacheEverything",
          "simple"
        )
      )

  case PREPARED_STATEMENT_CACHE_QUERIES
      extends PGProperty(
        "preparedStatementCacheQueries",
        "256",
        "Specifies the maximum number of entries in per-connection cache of prepared statements. A value of {@code 0} disables the cache."
      )

  case PREPARED_STATEMENT_CACHE_SIZE_MIB
      extends PGProperty(
        "preparedStatementCacheSizeMiB",
        "5",
        "Specifies the maximum size (in megabytes) of a per-connection prepared statement cache. A value of {@code 0} disables the cache."
      )

  case PREPARE_THRESHOLD
      extends PGProperty(
        "prepareThreshold",
        "5",
        "Statement prepare threshold. A value of {@code -1} stands for forceBinary"
      )

  case PROTOCOL_VERSION
      extends PGProperty(
        "protocolVersion",
        "3",
        "Force use of a particular protocol version when connecting, currently only version 3 is supported.",
        false,
        Array("3")
      )

  case QUERY_TIMEOUT
      extends PGProperty(
        "queryTimeout",
        "0",
        "The timeout value in seconds that the driver will wait for a query to execute."
      )

  case QUOTE_RETURNING_IDENTIFIERS
      extends PGProperty(
        "quoteReturningIdentifiers",
        "true",
        "Quote identifiers provided in returning array",
        false
      )

  case READ_ONLY
      extends PGProperty(
        "readOnly",
        "false",
        "Puts this connection in read-only mode"
      )

  case READ_ONLY_MODE
      extends PGProperty(
        "readOnlyMode",
        "transaction",
        "Controls the behavior when a connection is set to be read only, one of 'ignore', 'transaction', or 'always' "
          + "When 'ignore', setting readOnly has no effect. "
          + "When 'transaction' setting readOnly to 'true' will cause transactions to BEGIN READ ONLY if autocommit is 'false'. "
          + "When 'always' setting readOnly to 'true' will set the session to READ ONLY if autoCommit is 'true' "
          + "and the transaction to BEGIN READ ONLY if autocommit is 'false'.",
        false,
        Array("ignore", "transaction", "always")
      )

  case RECEIVE_BUFFER_SIZE
      extends PGProperty(
        "receiveBufferSize",
        "-1",
        "Socket read buffer size"
      )

  case REPLICATION
      extends PGProperty(
        "replication",
        null,
        "Connection parameter passed in startup message, one of 'true' or 'database' "
          + "Passing 'true' tells the backend to go into walsender mode, "
          + "wherein a small set of replication commands can be issued instead of SQL statements. "
          + "Only the simple query protocol can be used in walsender mode. "
          + "Passing 'database' as the value instructs walsender to connect "
          + "to the database specified in the dbname parameter, "
          + "which will allow the connection to be used for logical replication "
          + "from that database. "
          + "(backend >= 9.4)"
      )

  case REWRITE_BATCHED_INSERTS
      extends PGProperty(
        "reWriteBatchedInserts",
        "false",
        "Enable optimization to rewrite and collapse compatible INSERT statements that are batched."
      )

  case SEND_BUFFER_SIZE
      extends PGProperty(
        "sendBufferSize",
        "-1",
        "Socket write buffer size"
      )

  case SERVICE
      extends PGProperty(
        "service",
        null,
        "Service name to be searched in pg_service.conf resource"
      )

  case SOCKET_FACTORY
      extends PGProperty(
        "socketFactory",
        null,
        "Specify a socket factory for socket creation"
      )

  case SOCKET_FACTORY_ARG
      extends PGProperty(
        "socketFactoryArg",
        null,
        "Argument forwarded to constructor of SocketFactory class."
      )

  case SOCKET_TIMEOUT
      extends PGProperty(
        "socketTimeout",
        "0",
        "The timeout value in seconds max(2147484) used for socket read operations."
      )

  case SSL
      extends PGProperty(
        "ssl",
        null,
        "Control use of SSL (any non-null value causes SSL to be required)"
      )

  case SSL_CERT
      extends PGProperty(
        "sslcert",
        null,
        "The location of the client's SSL certificate"
      )

  case SSL_FACTORY
      extends PGProperty(
        "sslfactory",
        "org.postgresql.ssl.LibPQFactory",
        "Provide a SSLSocketFactory class when using SSL."
      )

  case SSL_FACTORY_ARG
      extends PGProperty(
        "sslfactoryarg",
        null,
        "Argument forwarded to constructor of SSLSocketFactory class."
      )

  case SSL_HOSTNAME_VERIFIER
      extends PGProperty(
        "sslhostnameverifier",
        null,
        "A class, implementing javax.net.ssl.HostnameVerifier that can verify the server"
      )

  case SSL_KEY
      extends PGProperty(
        "sslkey",
        null,
        "The location of the client's PKCS#8 SSL key"
      )

  case SSL_MODE
      extends PGProperty(
        "sslmode",
        null,
        "Parameter governing the use of SSL",
        false,
        Array(
          "disable",
          "allow",
          "prefer",
          "require",
          "verify-ca",
          "verify-full"
        )
      )

  case SSL_NEGOTIATION
      extends PGProperty(
        "sslNegotiation",
        "postgres",
        "This option controls whether the driver will perform its protocol\n"
          + "negotiation to request encryption from the server or will just\n"
          + "directly make a standard SSL connection. Traditional PostgreSQL\n"
          + "protocol negotiation is the default and the most flexible with\n"
          + "different server configurations. If the server is known to support\n"
          + "direct SSL connections then the latter requires one\n"
          + "fewer round trip reducing connection latency and also allows the use\n"
          + "of protocol agnostic SSL network tools.",
        false,
        Array("postgres", "direct")
      )

  case SSL_PASSWORD
      extends PGProperty(
        "sslpassword",
        null,
        "The password for the client's ssl key (ignored if sslpasswordcallback is set)"
      )

  case SSL_PASSWORD_CALLBACK
      extends PGProperty(
        "sslpasswordcallback",
        null,
        "A class, implementing javax.security.auth.callback.CallbackHandler that can handle PasswordCallback for the ssl password."
      )

  case SSL_RESPONSE_TIMEOUT
      extends PGProperty(
        "sslResponseTimeout",
        "5000",
        "Time in milliseconds we wait for a response from the server after requesting SSL upgrade"
      )

  case SSL_ROOT_CERT
      extends PGProperty(
        "sslrootcert",
        null,
        "The location of the root certificate for authenticating the server."
      )

  case SSPI_SERVICE_CLASS
      extends PGProperty(
        "sspiServiceClass",
        "POSTGRES",
        "The Windows SSPI service class for SPN"
      )

  case STRING_TYPE
      extends PGProperty(
        "stringtype",
        null,
        "The type to bind String parameters as (usually 'varchar', 'unspecified' allows implicit casting to other types)",
        false,
        Array("unspecified", "varchar")
      )

  case TARGET_SERVER_TYPE
      extends PGProperty(
        "targetServerType",
        "any",
        "Specifies what kind of server to connect",
        false,
        Array(
          "any",
          "primary",
          "master",
          "slave",
          "secondary",
          "preferSlave",
          "preferSecondary",
          "preferPrimary"
        )
      )

  case TCP_KEEP_ALIVE
      extends PGProperty(
        "tcpKeepAlive",
        "false",
        "Enable or disable TCP keep-alive. The default is {@code false}."
      )

  case TCP_NO_DELAY
      extends PGProperty(
        "tcpNoDelay",
        "true",
        "Enable or disable TCP no delay. The default is (@code true}."
      )

  case UNKNOWN_LENGTH
      extends PGProperty(
        "unknownLength",
        Integer.MAX_VALUE.toString,
        "Specifies the length to return for types of unknown length"
      )

  case USER
      extends PGProperty(
        "user",
        null,
        "Username to connect to the database as.",
        true
      )

  case USE_SPNEGO
      extends PGProperty(
        "useSpnego",
        "false",
        "Use SPNEGO in SSPI authentication requests"
      )

  case XML_FACTORY_FACTORY
      extends PGProperty(
        "xmlFactoryFactory",
        "",
        "Factory class to instantiate factories for XML processing"
      )

  /** Returns the name of the connection parameter. The name is the key that
    * must be used in JDBC URL or in Driver properties.
    */
  def getName(): String = _name

  /** Returns the default value for this connection parameter.
    */
  def getDefaultValue(): String | Null = _defaultValue

  /** Returns whether this parameter is required.
    */
  def isRequired(): Boolean = _required

  /** Returns the description for this connection parameter.
    */
  def getDescription(): String = _description

  /** Returns the available values for this connection parameter.
    */
  def getChoices(): Array[String] | Null = _choices

  /** Returns the value of the connection parameter from the given Properties or
    * the default value.
    */
  def getOrDefault(properties: Properties): String | Null =
    properties.getProperty(_name, _defaultValue)

  /** Returns the value of the connection parameter from the given Properties or
    * the default value.
    */
  @deprecated("use getOrDefault(Properties) instead")
  def get(properties: Properties): String | Null =
    getOrDefault(properties)

  /** Returns the value of the connection parameter from the given Properties or
    * null if there is no default value.
    */
  def getOrNull(properties: Properties): String | Null =
    properties.getProperty(_name)

  /** Set the value for this connection parameter in the given Properties.
    */
  def set(properties: Properties, value: String | Null): Unit =
    if value == null then properties.remove(_name)
    else properties.setProperty(_name, value)

  /** Return the boolean value for this connection parameter in the given
    * Properties.
    */
  def getBoolean(properties: Properties): Boolean =
    java.lang.Boolean.parseBoolean(getOrDefault(properties))

  /** Return the int value for this connection parameter in the given
    * Properties. Prefer the use of getInt(Properties) anywhere you can throw a
    * SQLException.
    */
  def getIntNoCheck(properties: Properties): Int = {
    val value = getOrDefault(properties)
    Integer.parseInt(value.asInstanceOf[String])
  }

  /** Return the int value for this connection parameter in the given
    * Properties.
    */
  @throws[PSQLException]
  def getInt(properties: Properties): Int = {
    val value = getOrDefault(properties)
    try Integer.parseInt(value.asInstanceOf[String])
    catch {
      case nfe: NumberFormatException =>
        throw new PSQLException(
          GT.tr(
            "{0} parameter value must be an integer but was: {1}",
            getName(),
            value
          ),
          PSQLState.INVALID_PARAMETER_VALUE,
          nfe
        )
    }
  }

  /** Return the Integer value for this connection parameter in the given
    * Properties.
    */
  @throws[PSQLException]
  def getInteger(properties: Properties): Integer | Null = {
    val value = getOrDefault(properties)
    if value == null then null
    else
      try Integer.valueOf(Integer.parseInt(value))
      catch {
        case nfe: NumberFormatException =>
          throw new PSQLException(
            GT.tr(
              "{0} parameter value must be an integer but was: {1}",
              getName(),
              value
            ),
            PSQLState.INVALID_PARAMETER_VALUE,
            nfe
          )
      }
  }

  /** Set the boolean value for this connection parameter in the given
    * Properties.
    */
  def set(properties: Properties, value: Boolean): Unit =
    properties.setProperty(_name, java.lang.Boolean.toString(value))

  /** Set the int value for this connection parameter in the given Properties.
    */
  def set(properties: Properties, value: Int): Unit =
    properties.setProperty(_name, Integer.toString(value))

  /** Test whether this property is present in the given Properties.
    */
  def isPresent(properties: Properties): Boolean =
    getSetString(properties) != null

  /** Convert this connection parameter and the value read from the given
    * Properties into a DriverPropertyInfo.
    */
  def toDriverPropertyInfo(properties: Properties): DriverPropertyInfo = {
    val propertyInfo = new DriverPropertyInfo(_name, getOrDefault(properties))
    propertyInfo.required = _required
    propertyInfo.description = _description
    propertyInfo.choices = _choices
    propertyInfo
  }

  /** Return the property if exists but avoiding the default. Allowing the
    * caller to detect the lack of a property.
    */
  def getSetString(properties: Properties): String | Null = {
    val o = properties.get(_name)
    o match {
      case s: String => s
      case _         => null
    }
  }
}

object PGProperty {

  private val PROPS_BY_NAME: java.util.Map[String, PGProperty] = {
    val map = new java.util.HashMap[String, PGProperty]()
    for (prop <- PGProperty.values) {
      if map.put(prop.getName(), prop) != null then
        throw new IllegalStateException(
          "Duplicate PGProperty name: " + prop.getName()
        )
    }
    map
  }

  def forName(name: String): PGProperty | Null =
    PROPS_BY_NAME.get(name)
}
