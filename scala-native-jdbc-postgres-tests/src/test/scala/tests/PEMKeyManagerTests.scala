/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package tests

import java.io.File
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.AclEntry
import java.nio.file.attribute.AclEntryPermission
import java.nio.file.attribute.AclEntryType
import java.nio.file.attribute.AclFileAttributeView
import java.nio.file.attribute.PosixFilePermission
import java.nio.file.attribute.UserPrincipal
import java.sql.Connection
import java.util.{ArrayList, EnumSet, HashSet, Properties}
import java.util.logging.Logger

import javax.security.auth.x500.X500Principal

import org.postgresql.PGProperty
import org.postgresql.core.ServerVersion
import org.postgresql.ssl.PEMKeyManager

/** Ported from pgjdbc's PEMKeyManagerTest.java. */
class PEMKeyManagerTests extends munit.FunSuite:
  override val munitTimeout = scala.concurrent.duration.Duration(30, "s")

  private val LOGGER = Logger.getLogger(classOf[PEMKeyManagerTests].getName)

  private var originalPosixPermissions: java.util.Set[PosixFilePermission] = null
  private var originalAclPermissions: java.util.List[AclEntry] = null
  private var keyFilePath: Path = null

  /**
   * Let's attempt to make the goodclient.key file to have correct permissions (owner read-only permissions).
   * If it's not possible, lets not fail, and go ahead with the tests.
   */
  override def beforeEach(context: BeforeEach): Unit =
    try
      val keyFilePathStr = TestUtil.getSslTestCertPath("goodclient.key")
      val keyFile = new File(keyFilePathStr)

      if keyFile.exists() then
        keyFilePath = keyFile.toPath

        // Check if the file system supports POSIX permissions
        if Files.getFileAttributeView(keyFilePath, classOf[java.nio.file.attribute.PosixFileAttributeView]) != null then
          // Save original POSIX permissions
          originalPosixPermissions = Files.getPosixFilePermissions(keyFilePath)
          LOGGER.info("Saved original POSIX permissions for " + keyFilePathStr)

          // Set POSIX permissions to 400 (read-only for owner)
          val perms = new HashSet[PosixFilePermission]()
          perms.add(PosixFilePermission.OWNER_READ)
          Files.setPosixFilePermissions(keyFilePath, perms)
          LOGGER.info("Set POSIX permissions to 400 for " + keyFilePathStr)
        else
          // Windows: Save original ACL and set owner-only read permissions
          val aclView = Files.getFileAttributeView(keyFilePath, classOf[AclFileAttributeView])
          if aclView != null then
            originalAclPermissions = aclView.getAcl
            LOGGER.info("Saved original ACL permissions for " + keyFilePathStr)
          setWindowsOwnerOnlyPermissions(keyFilePath)
          LOGGER.info("Set Windows ACL permissions to owner read-only for " + keyFilePathStr)
    catch
      case e: Exception =>
        // Log and ignore permission setting errors - tests may still pass
        LOGGER.warning("Failed to set file permissions for goodclient.key: " + e.getMessage)

  /**
   * Restores the original file permissions that were saved in beforeEach.
   */
  override def afterEach(context: AfterEach): Unit =
    try
      if keyFilePath != null && Files.exists(keyFilePath) then
        // Restore POSIX permissions if they were saved
        if originalPosixPermissions != null then
          Files.setPosixFilePermissions(keyFilePath, originalPosixPermissions)
          LOGGER.info("Restored original POSIX permissions for " + keyFilePath)
          originalPosixPermissions = null

        // Restore ACL permissions if they were saved
        if originalAclPermissions != null then
          val aclView = Files.getFileAttributeView(keyFilePath, classOf[AclFileAttributeView])
          if aclView != null then
            aclView.setAcl(originalAclPermissions)
            LOGGER.info("Restored original ACL permissions for " + keyFilePath)
          originalAclPermissions = null

        keyFilePath = null
    catch
      case e: Exception =>
        // Log and ignore permission restoration errors
        LOGGER.warning("Failed to restore file permissions for goodclient.key: " + e.getMessage)

  /**
   * Sets Windows ACL permissions to allow only the owner to read the file.
   * This is equivalent to chmod 400 on Unix systems.
   */
  private def setWindowsOwnerOnlyPermissions(path: Path): Unit =
    val aclView = Files.getFileAttributeView(path, classOf[AclFileAttributeView])
    if aclView == null then return // ACL not supported

    val owner = Files.getOwner(path)

    // Create ACL entry that grants only read permissions to the owner
    val entry = AclEntry.newBuilder()
      .setType(AclEntryType.ALLOW)
      .setPrincipal(owner)
      .setPermissions(
        EnumSet.of(
          AclEntryPermission.READ_DATA,
          AclEntryPermission.READ_ATTRIBUTES,
          AclEntryPermission.READ_NAMED_ATTRS,
          AclEntryPermission.SYNCHRONIZE
        )
      )
      .build()

    // Set the ACL with only the owner's read permissions
    val acl = new ArrayList[AclEntry]()
    acl.add(entry)
    aclView.setAcl(acl)

  test("TestChooseClientAlias") {
    val sslKeyFile = TestUtil.getSslTestCertPath("goodclient.key")
    val sslCertFile = TestUtil.getSslTestCertPath("goodclient.crt")
    val pemKeyManager = new PEMKeyManager(sslKeyFile, sslCertFile, "RSA")

    val testPrincipal = new X500Principal("CN=root certificate, O=PgJdbc test, ST=CA, C=US")
    val issuers: Array[java.security.Principal] = Array(testPrincipal)

    val validKeyType = pemKeyManager.chooseClientAlias(Array("RSA"), issuers, null)
    assertNotNull(validKeyType)

    val ignoresCase = pemKeyManager.chooseClientAlias(Array("rsa"), issuers, null)
    assertNotNull(ignoresCase)

    val invalidKeyType = pemKeyManager.chooseClientAlias(Array("EC"), issuers, null)
    assertNull(invalidKeyType)

    val containsValidKeyType = pemKeyManager.chooseClientAlias(Array("EC", "RSA"), issuers, null)
    assertNotNull(containsValidKeyType)

    val ignoresBlank = pemKeyManager.chooseClientAlias(Array.empty[String], issuers, null)
    assertNotNull(ignoresBlank)
  }

  test("TestGoodClientPEM") {
    TestUtil.assumeHaveMinimumServerVersion(ServerVersion.v9_5)
    TestUtil.assumeSslTestsEnabled()

    val props = new Properties()
    PGProperty.SSL_MODE.set(props, "prefer")
    PGProperty.SSL_KEY.set(props, TestUtil.getSslTestCertPath("goodclient.key"))
    PGProperty.SSL_CERT.set(props, TestUtil.getSslTestCertPath("goodclient.crt"))
    PGProperty.PEM_KEY_ALGORITHM.set(props, "RSA")

    val conn = TestUtil.openDB(props)
    try
      val sslUsed = TestUtil.queryForBoolean(conn, "SELECT ssl FROM pg_stat_ssl WHERE pid = pg_backend_pid()")
      assert(sslUsed, "SSL should be in use")
    finally
      conn.close()
  }

  private def assertNotNull(value: Any): Unit =
    assert(value != null, "Expected non-null value")

  private def assertNull(value: Any): Unit =
    assert(value == null, s"Expected null but got: $value")
