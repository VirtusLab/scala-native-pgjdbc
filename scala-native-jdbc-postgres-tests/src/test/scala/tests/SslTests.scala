/*
 * Copyright (c) 2018, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.{EOFException, FileNotFoundException}
import java.net.SocketException
import java.security.cert.CertPathValidatorException
import java.sql.{Connection, SQLException}
import java.util.{Locale, Properties}
import javax.net.ssl.SSLHandshakeException

import org.postgresql.PGProperty
import org.postgresql.core.{ServerVersion, Version}
import org.postgresql.jdbc.{GSSEncMode, SslMode, SslNegotiation}
import org.postgresql.util.PSQLState

/** Ported from pgjdbc's SslTest.java. */
class SslTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(120, "s")
  override val munitIgnore: Boolean =
    sys.env.getOrElse("PG_SSL_TESTS_ENABLED", "false") != "true"

  // --- Enums ---

  enum Hostname(val value: String):
    case GOOD extends Hostname("localhost")
    case BAD extends Hostname("127.0.0.1")

  enum TestDatabase:
    case hostdb, hostnossldb, hostssldb, hostsslcertdb, certdb

    def requiresClientCert: Boolean = this == certdb || this == hostsslcertdb
    def requiresSsl: Boolean = this == certdb || this == hostssldb || this == hostsslcertdb
    def rejectsSsl: Boolean = this == hostnossldb

  enum ClientCertificate(val fileName: String):
    case EMPTY extends ClientCertificate("")
    case GOOD extends ClientCertificate("goodclient")
    case BAD extends ClientCertificate("badclient")

  enum ClientRootCertificate(val fileName: String):
    case EMPTY extends ClientRootCertificate("")
    case GOOD extends ClientRootCertificate("goodroot")
    case BAD extends ClientRootCertificate("badroot")

  enum ChannelBinding(val value: String):
    case DISABLE extends ChannelBinding("disable")
    case PREFER extends ChannelBinding("prefer")
    case REQUIRE extends ChannelBinding("require")

  enum Role(val passwordEncryption: String, val username: String):
    case CLIENT_CERT_ROLE extends Role("md5", TestUtil.getUser())
    case MD5_ROLE extends Role("md5", "ssl_test_md5")
    case SCRAM_ROLE extends Role("scram-sha-256", "ssl_test_scram")

    def getPassword: String = "ssl_test_pass_" + productPrefix.toLowerCase(Locale.ROOT)

  // --- Test parameters ---

  case class SslTestParams(
      host: Hostname,
      db: TestDatabase,
      sslmode: SslMode,
      channelBinding: ChannelBinding,
      sslNegotiation: SslNegotiation,
      clientCertificate: ClientCertificate,
      clientRootCertificate: ClientRootCertificate,
      gssEncMode: GSSEncMode,
      clientRole: Role
  ):
    override def toString: String =
      s"host=$host, db=$db, sslmode=$sslmode, channelBinding=$channelBinding, " +
        s"sslNegotiation=$sslNegotiation, clientCert=$clientCertificate, " +
        s"rootCert=$clientRootCertificate, gssEncMode=$gssEncMode, role=$clientRole"

  // --- Data generation ---

  private def data(): List[SslTestParams] =
    val conn = TestUtil.openDB()
    val serverVersion =
      try ServerVersion.from(conn.getMetaData.getDatabaseProductVersion)
      finally conn.close()

    val tests = scala.collection.mutable.ListBuffer[SslTestParams]()

    for sslNegotiation <- SslNegotiation.values do
      if sslNegotiation == SslNegotiation.DIRECT
        && serverVersion.getVersionNum() < ServerVersion.v17.getVersionNum()
      then () // skip direct connection unless we have version 17
      else
        for sslMode <- SslMode.VALUES do
          if sslMode == SslMode.DISABLE && sslNegotiation == SslNegotiation.DIRECT then
            () // same as DISABLE + POSTGRESQL
          else
            for channelBinding <- ChannelBinding.values do
              if serverVersion.getVersionNum() < ServerVersion.v11.getVersionNum()
                && channelBinding != ChannelBinding.DISABLE
              then () // channel binding requires PG 11+
              else
                for hostname <- Hostname.values do
                  for database <- TestDatabase.values do
                    if database.rejectsSsl && sslNegotiation == SslNegotiation.DIRECT then
                      () // DB rejects TLS, no point testing direct
                    else
                      for clientCertificate <- ClientCertificate.values do
                        for rootCertificate <- ClientRootCertificate.values do
                          if (sslMode == SslMode.DISABLE || database.rejectsSsl)
                            && (clientCertificate != ClientCertificate.EMPTY
                              || rootCertificate != ClientRootCertificate.EMPTY)
                          then () // SSL disabled => certs not used
                          else if database.rejectsSsl
                            && (sslMode.verifyCertificate() || hostname == Hostname.BAD)
                          then () // DB rejects SSL, no point testing verify-full etc
                          else
                            for gssEncMode <- GSSEncMode.values do
                              if gssEncMode == GSSEncMode.REQUIRE then
                                () // TODO: support gss tests
                              else
                                for role <- Role.values do
                                  if clientCertificate != ClientCertificate.EMPTY && role != Role.CLIENT_CERT_ROLE then
                                    () // skip client certs for non-cert roles
                                  else if serverVersion.getVersionNum() < ServerVersion.v10.getVersionNum() && role != Role.CLIENT_CERT_ROLE then
                                    () // PG <10 only boolean password_encryption
                                  else if channelBinding == ChannelBinding.REQUIRE && role == Role.CLIENT_CERT_ROLE
                                    && database != TestDatabase.certdb
                                  then
                                    () // TODO: need certs for scram users
                                  else
                                    tests += SslTestParams(
                                      hostname, database, sslMode, channelBinding, sslNegotiation,
                                      clientCertificate, rootCertificate, gssEncMode, role
                                    )
    tests.toList

  // --- Setup / Teardown ---

  override def beforeAll(): Unit =
    val conn = TestUtil.openPrivilegedDB()
    try
      if TestUtil.haveMinimumServerVersion(conn, ServerVersion.v10) then
        for role <- Role.values if role != Role.CLIENT_CERT_ROLE do
          TestUtil.execute(conn, s"SET password_encryption = '${role.passwordEncryption}'")
          TestUtil.execute(conn, s"DROP ROLE IF EXISTS ${role.username}")
          TestUtil.execute(conn, s"CREATE ROLE ${role.username} WITH LOGIN PASSWORD '${role.getPassword}'")
    finally
      conn.close()

  override def afterAll(): Unit =
    try
      val conn = TestUtil.openPrivilegedDB()
      try
        for role <- Role.values if role != Role.CLIENT_CERT_ROLE do
          TestUtil.execute(conn, s"DROP ROLE IF EXISTS ${role.username}")
      finally
        conn.close()
    catch
      case _: Exception => () // best-effort cleanup

  // --- Helper methods ---

  private def contains(value: String, substring: String): Boolean =
    value != null && value.contains(substring)

  private def assertClientCertRequired(e: SQLException, caseName: String): Unit =
    if e == null then fail(s"$caseName should result in failure of client validation")
    assertEquals(
      e.getSQLState,
      PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState(),
      s"$caseName ==> INVALID_AUTHORIZATION_SPECIFICATION is expected"
    )

  private def findCause[T <: Throwable](t: Throwable, cause: Class[T]): T =
    var current: Throwable = t
    while current != null do
      if cause.isInstance(current) then return cause.cast(current)
      current = current.getCause
    null.asInstanceOf[T]

  private def checkErrorCodes(params: SslTestParams, e: SQLException): Unit =
    import params.*

    if e != null && e.getCause.isInstanceOf[FileNotFoundException]
      && clientRootCertificate != ClientRootCertificate.EMPTY
    then
      fail("FileNotFoundException => it looks like a configuration failure")

    if clientRootCertificate == ClientRootCertificate.EMPTY
      && (sslmode == SslMode.VERIFY_CA || sslmode == SslMode.VERIFY_FULL)
    then
      val caseName = s"rootCertificate is missing and sslmode=$sslmode"
      if e == null then fail(s"$caseName should result in FileNotFound exception for root certificate")
      assertEquals(e.getSQLState, PSQLState.CONNECTION_FAILURE.getState(), s"$caseName ==> CONNECTION_FAILURE is expected")
      val fnf = findCause(e, classOf[FileNotFoundException])
      if fnf == null then fail(s"$caseName ==> FileNotFoundException should be present in getCause chain")
      return

    if db.requiresSsl && sslmode == SslMode.DISABLE then
      val caseName = s"sslmode=DISABLE and database $db requires SSL"
      if e == null then fail(s"$caseName should result in connection failure")
      assertEquals(e.getSQLState, PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState(), s"$caseName ==> INVALID_AUTHORIZATION_SPECIFICATION is expected")
      return

    if db.rejectsSsl && sslmode.requireEncryption() then
      val caseName = s"database $db rejects SSL, and sslmode $sslmode requires encryption"
      if e == null then fail(s"$caseName should result in connection failure")
      assertEquals(e.getSQLState, PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState(), s"$caseName ==> INVALID_AUTHORIZATION_SPECIFICATION is expected")
      return

    // Server certificate, server hostname, and client certificate can be validated in any order
    var errors: List[AssertionError] = Nil

    try
      if assertServerCertificate(params, e) then return
    catch
      case ae: AssertionError =>
        if e != null then ae.addSuppressed(e)
        errors = errors :+ ae

    try
      if assertServerHostname(params, e) then return
    catch
      case ae: AssertionError =>
        if e != null then ae.addSuppressed(e)
        errors = errors :+ ae

    try
      if assertClientCertificate(params, e) then return
    catch
      case ae: AssertionError =>
        if e != null then ae.addSuppressed(e)
        errors = errors :+ ae

    try
      if assertChannelBinding(params, e) then return
    catch
      case ae: AssertionError =>
        if e != null then ae.addSuppressed(e)
        errors = errors :+ ae

    if sslmode == SslMode.ALLOW && db.requiresSsl then
      val caseName = s"sslmode=ALLOW and db $db requires SSL, and there are expected SSL failures"
      if errors.isEmpty then
        if e != null then fail(s"$caseName ==> connection should be upgraded to SSL with no failures")
      else
        try
          if e == null then fail(s"$caseName ==> connection should fail")
          assertEquals(e.getSQLState, PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState(), s"$caseName ==> INVALID_AUTHORIZATION_SPECIFICATION is expected")
        catch
          case er: AssertionError =>
            errors.foreach(er.addSuppressed)
            throw er
      return

    if errors.isEmpty then
      if e == null then return
      fail("SQLException present when it was not expected")

    val firstError = errors.head
    if errors.size == 1 then throw firstError

    errors.tail.foreach(firstError.addSuppressed)
    throw firstError

  private def assertServerCertificate(params: SslTestParams, e: SQLException): Boolean =
    import params.*
    if clientRootCertificate == ClientRootCertificate.GOOD
      || (sslmode != SslMode.VERIFY_CA && sslmode != SslMode.VERIFY_FULL)
    then return false

    val caseName = s"Server certificate is $clientRootCertificate + sslmode=$sslmode"
    if e == null then fail(s"$caseName should result in failure of server validation")

    assertEquals(e.getSQLState, PSQLState.CONNECTION_FAILURE.getState(), s"$caseName ==> CONNECTION_FAILURE is expected")
    val validatorEx = findCause(e, classOf[CertPathValidatorException])
    if validatorEx == null then
      fail(s"$caseName ==> exception should be caused by CertPathValidatorException, but no CertPathValidatorException is present in the getCause chain")
    assertEquals(validatorEx.getReason.toString, "NO_TRUST_ANCHOR", s"$caseName ==> CertPathValidatorException.getReason")
    true

  private def assertServerHostname(params: SslTestParams, e: SQLException): Boolean =
    import params.*
    if sslmode != SslMode.VERIFY_FULL || host != Hostname.BAD then return false

    val caseName = "VERIFY_FULL + hostname that does not match server certificate"
    if e == null then fail(s"$caseName ==> CONNECTION_FAILURE expected")
    assertEquals(e.getSQLState, PSQLState.CONNECTION_FAILURE.getState(), s"$caseName ==> CONNECTION_FAILURE is expected")
    val message = e.getMessage
    if message == null || !message.contains("PgjdbcHostnameVerifier") then
      fail(s"$caseName ==> message should contain 'PgjdbcHostnameVerifier'. Actual message is $message")
    true

  private def assertChannelBinding(params: SslTestParams, e: SQLException): Boolean =
    import params.*
    if channelBinding != ChannelBinding.REQUIRE then return false

    if sslmode == SslMode.DISABLE then
      val caseName = "channelBinding=require + sslmode=disable"
      if e == null then fail(s"$caseName ==> CONNECTION_REJECTED expected")
      assertEquals(e.getSQLState, PSQLState.CONNECTION_REJECTED.getState(), s"$caseName ==> CONNECTION_REJECTED is expected as channelBinding requires TLS")
      return true

    if db.rejectsSsl then
      val caseName = "channelBinding=require + db.rejectsSsl()"
      if e == null then fail(s"$caseName ==> CONNECTION_REJECTED expected")
      if sslmode == SslMode.PREFER
        && e.getSQLState == PSQLState.INVALID_AUTHORIZATION_SPECIFICATION.getState()
        && e.getMessage.contains("pg_hba.conf")
      then return true
      assertEquals(e.getSQLState, PSQLState.CONNECTION_REJECTED.getState(), s"$caseName ==> CONNECTION_REJECTED is expected as channelBinding requires TLS")
      return true

    if sslmode == SslMode.ALLOW && !db.requiresSsl then
      val caseName = "channelBinding=require + sslMode=allow + !db.requiresSsl()"
      if e == null then fail(s"$caseName ==> CONNECTION_REJECTED expected")
      assertEquals(e.getSQLState, PSQLState.CONNECTION_REJECTED.getState(), s"$caseName ==> CONNECTION_REJECTED is expected as channelBinding requires TLS")
      return true

    if db == TestDatabase.certdb then
      val caseName = "channelBinding=require + db=certdb"
      if e == null then fail(s"$caseName ==> CONNECTION_REJECTED expected")
      assertEquals(e.getSQLState, PSQLState.CONNECTION_REJECTED.getState(), s"$caseName ==> CONNECTION_REJECTED is expected as channelBinding requires SCRAM auth type, not cert")
      return true

    if clientRole == Role.MD5_ROLE then
      val caseName = "channelBinding=require + authType=md5"
      if e == null then fail(s"$caseName ==> CONNECTION_REJECTED expected")
      assertEquals(e.getSQLState, PSQLState.CONNECTION_REJECTED.getState(), s"$caseName ==> CONNECTION_REJECTED is expected as channelBinding requires SCRAM auth type, not md5")
      return true

    false

  private def assertClientCertificate(params: SslTestParams, e: SQLException): Boolean =
    import params.*
    if db.requiresClientCert && clientCertificate == ClientCertificate.EMPTY then
      val caseName = s"client certificate was not sent and database $db requires client certificate"
      assertClientCertRequired(e, caseName)
      return true

    if clientCertificate != ClientCertificate.BAD then return false
    if !db.requiresSsl && channelBinding != ChannelBinding.REQUIRE
      && (sslmode == SslMode.DISABLE || sslmode == SslMode.ALLOW)
    then return false

    val caseName = s"BAD client certificate, and database $db requires one"
    if e == null then fail(s"$caseName should result in failure of client validation")

    if e.getSQLState != PSQLState.CONNECTION_FAILURE.getState()
      && !(clientCertificate == ClientCertificate.BAD
        && e.getSQLState == PSQLState.CONNECTION_UNABLE_TO_CONNECT.getState())
    then
      fail(s"$caseName ==> CONNECTION_FAILURE(08006) or CONNECTION_UNABLE_TO_CONNECT(08001) is expected, got ${e.getSQLState}")

    val brokenPipe = findCause(e, classOf[SocketException])
    if brokenPipe != null then
      if contains(brokenPipe.getMessage, "Broken pipe") then return true
      if contains(brokenPipe.getMessage, "Invalid argument") then return true
      fail(s"$caseName ==> Invalid Exception, actual exception was ${brokenPipe.getMessage}")
      return true

    val eofException = findCause(e, classOf[EOFException])
    if eofException != null then return true

    val handshakeException = findCause(e, classOf[SSLHandshakeException])
    if handshakeException != null then
      val handshakeMessage = handshakeException.getMessage
      if !contains(handshakeMessage, "unknown_ca") && !contains(handshakeMessage, "decrypt_error") then
        fail(s"$caseName ==> server should have terminated the connection (expected 'unknown_ca' or 'decrypt_error'), actual exception was $handshakeMessage")
      return true

    fail(s"$caseName ==> exception should be caused by SocketException(broken pipe) or EOFException, or SSLHandshakeException. No exceptions of such kind are present in the getCause chain")
    false

  // --- Test generation ---

  private lazy val testParams: List[SslTestParams] =
    try data()
    catch case _: Exception => Nil // data generation requires DB; tests will be skipped via beforeAll

  for params <- testParams do
    test(s"run: $params") {
      val props = new Properties()
      if params.clientRole != Role.CLIENT_CERT_ROLE then
        PGProperty.USER.set(props, params.clientRole.username)
        PGProperty.PASSWORD.set(props, params.clientRole.getPassword)
      TestUtil.setTestUrlProperty(props, PGProperty.PG_HOST, params.host.value)
      TestUtil.setTestUrlProperty(props, PGProperty.PG_DBNAME, params.db.toString)
      PGProperty.SSL_MODE.set(props, params.sslmode.value)
      PGProperty.SSL_NEGOTIATION.set(props, params.sslNegotiation.value())
      PGProperty.CHANNEL_BINDING.set(props, params.channelBinding.value)
      PGProperty.GSS_ENC_MODE.set(props, params.gssEncMode.value)
      if params.clientCertificate == ClientCertificate.EMPTY then
        PGProperty.SSL_CERT.set(props, "")
        PGProperty.SSL_KEY.set(props, "")
      else
        PGProperty.SSL_CERT.set(props, TestUtil.getSslTestCertPath(params.clientCertificate.fileName + ".crt"))
        PGProperty.SSL_KEY.set(props, TestUtil.getSslTestCertPath(params.clientCertificate.fileName + ".p12"))
      if params.clientRootCertificate == ClientRootCertificate.EMPTY then
        PGProperty.SSL_ROOT_CERT.set(props, "")
      else
        PGProperty.SSL_ROOT_CERT.set(props, TestUtil.getSslTestCertPath(params.clientRootCertificate.fileName + ".crt"))

      try
        val conn = TestUtil.openDB(props)
        try
          val sslUsed = TestUtil.queryForBoolean(conn, "SELECT ssl_is_used()")
          if params.sslmode == SslMode.ALLOW then
            assertEquals(sslUsed, params.db.requiresSsl, "SSL should be used if the DB requires SSL")
          else
            assertEquals(
              sslUsed,
              params.sslmode != SslMode.DISABLE && !params.db.rejectsSsl,
              "SSL should be used unless it is disabled or the DB rejects it"
            )
          if params.channelBinding == ChannelBinding.REQUIRE then
            assert(sslUsed, "channelBinding=require requires SSL")
          checkErrorCodes(params, null)
        finally
          conn.close()
      catch
        case e: SQLException =>
          try
            checkErrorCodes(params, e)
          catch
            case ae: AssertionError =>
              ae.initCause(e)
              throw ae
    }
