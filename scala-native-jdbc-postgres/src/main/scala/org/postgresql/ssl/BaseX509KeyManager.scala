/*
 * Copyright (c) 2025, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import org.postgresql.util.{GT, PSQLException, PSQLState}

import java.io.IOException
import java.net.Socket
import java.nio.file.{Files, Path}
import java.nio.file.attribute.{AclEntryPermission, AclFileAttributeView, PosixFilePermission, PosixFilePermissions}
import java.security.Principal
import java.security.cert.X509Certificate
import javax.net.ssl.X509KeyManager
import javax.security.auth.x500.X500Principal

abstract class BaseX509KeyManager extends X509KeyManager {

  protected var error: PSQLException | Null = null

  /** getCertificateChain and getPrivateKey cannot throw exceptions, therefore any exception is
    * stored in [[error]] and can be raised by this method.
    *
    * @throws PSQLException
    *   if any exception is stored in [[error]] and can be raised
    */
  @throws[PSQLException]
  def throwKeyManagerException(): Unit = {
    if (error != null) {
      throw error.nn
    }
  }

  override def getClientAliases(keyType: String, principals: Array[Principal] | Null): Array[String] | Null = {
    val alias = chooseClientAlias(Array[String](keyType), principals, null: Socket)
    if (alias == null) null else Array[String](alias)
  }

  override def chooseClientAlias(
      keyType: Array[String],
      principals: Array[Principal] | Null,
      socket: Socket | Null
  ): String | Null = {
    if (principals == null || principals.length == 0) {
      // Postgres 8.4 and earlier do not send the list of accepted certificate authorities
      // to the client. See BUG #5468. We only hope, that our certificate will be accepted.
      "user"
    } else {
      // Sending a wrong certificate makes the connection rejected, even, if clientcert=0 in
      // pg_hba.conf.
      // therefore we only send our certificate, if the issuer is listed in issuers
      val certchain = getCertificateChain("user")
      if (certchain == null) {
        null
      } else {
        val cert = certchain(certchain.length - 1)
        val ourissuer: X500Principal = cert.getIssuerX500Principal()
        val certKeyType = cert.getPublicKey().getAlgorithm()
        var keyTypeFound = false
        var found = false
        if (keyType != null && keyType.length > 0) {
          for (kt <- keyType) {
            if (kt.equalsIgnoreCase(certKeyType)) {
              keyTypeFound = true
            }
          }
        } else {
          // If no key types were passed in, assume we don't care
          // about checking that the cert uses a particular key type.
          keyTypeFound = true
        }
        if (keyTypeFound) {
          for (issuer <- principals.nn) {
            if (ourissuer.equals(issuer)) {
              found = keyTypeFound
            }
          }
        }
        if (found) "user" else null
      }
    }
  }

  override def getServerAliases(s: String, principals: Array[Principal] | Null): Array[String] | Null =
    new Array[String](0)

  override def chooseServerAlias(
      s: String,
      principals: Array[Principal] | Null,
      socket: Socket | Null
  ): String | Null =
    // we are not a server
    null
}

object BaseX509KeyManager {

  /** Validates that the private key file has secure permissions (owner-only readable). On POSIX
    * systems, ensures no group or other permissions are set. On Windows systems, checks ACLs to
    * ensure only the owner and trusted system accounts have access.
    *
    * @param keyPath
    *   the path to the private key file
    * @throws PSQLException
    *   if the file has insecure permissions
    */
  @throws[PSQLException]
  def validateKeyFilePermissions(keyPath: Path): Unit = {
    // Try POSIX permissions first (Linux, macOS, Unix)
    if (validatePosixPermissions(keyPath)) {
      return
    }

    // If POSIX is not supported, try Windows ACL permissions
    if (validateWindowsAclPermissions(keyPath)) {
      return
    }

    throw new PSQLException(
      GT.tr("Unable to retrieve the permissions of the private key file \"{0}\"", keyPath.toString()),
      PSQLState.CONNECTION_FAILURE
    )
  }

  /** Validates POSIX file permissions of key.
    *
    * @param keyPath
    *   the path to the private key file
    * @return
    *   true if validation succeeded (permissions are secure), false if POSIX is not supported
    * @throws PSQLException
    *   if the file has insecure permissions
    */
  @throws[PSQLException]
  private def validatePosixPermissions(keyPath: Path): Boolean = {
    try {
      val permissions = Files.getPosixFilePermissions(keyPath)

      val hasGroupPerms = permissions.contains(PosixFilePermission.GROUP_READ) ||
        permissions.contains(PosixFilePermission.GROUP_WRITE) ||
        permissions.contains(PosixFilePermission.GROUP_EXECUTE)

      val hasOtherPerms = permissions.contains(PosixFilePermission.OTHERS_READ) ||
        permissions.contains(PosixFilePermission.OTHERS_WRITE) ||
        permissions.contains(PosixFilePermission.OTHERS_EXECUTE)

      if (hasGroupPerms || hasOtherPerms) {
        throw new PSQLException(
          GT.tr(
            "Private key file \"{0}\" has insecure permissions. "
              + "Permissions for group and other must be revoked. "
              + "Current permissions: {1}",
            keyPath.toString(),
            PosixFilePermissions.toString(permissions)
          ),
          PSQLState.CONNECTION_FAILURE
        )
      }
      true
    } catch {
      case e: UnsupportedOperationException => false
      case e: IOException =>
        throw new PSQLException(
          GT.tr("Could not read permissions for private key file \"{0}\"", keyPath.toString()),
          PSQLState.CONNECTION_FAILURE,
          e
        )
    }
  }

  /** Validates Windows ACL permissions of the key file.
    *
    * @param keyPath
    *   the path to the private key file
    * @return
    *   true if validation succeeded (permissions are secure), false if ACL is not supported
    * @throws PSQLException
    *   if the file has insecure permissions
    */
  @throws[PSQLException]
  private def validateWindowsAclPermissions(keyPath: Path): Boolean = {
    try {
      val aclView = Files.getFileAttributeView(keyPath, classOf[AclFileAttributeView])
      if (aclView == null) {
        return false
      }

      val owner = aclView.getOwner()
      val aclEntries = aclView.getAcl()

      val it = aclEntries.iterator()
      while (it.hasNext()) {
        val entry = it.next()
        val principal = entry.principal()
        val principalName = principal.getName()

        // Allow owner, SYSTEM, and Administrators (these are trusted on Windows)
        val isTrustedPrincipal = principal.equals(owner) ||
          principalName.equals("NT AUTHORITY\\SYSTEM") ||
          principalName.equals("BUILTIN\\Administrators") ||
          principalName.endsWith("\\Administrators")

        if (!isTrustedPrincipal) {
          // Check if this non-owner principal has READ permission
          val permissions = entry.permissions()
          if (
            permissions.contains(AclEntryPermission.READ_DATA) ||
            permissions.contains(AclEntryPermission.READ_ATTRIBUTES) ||
            permissions.contains(AclEntryPermission.READ_NAMED_ATTRS)
          ) {
            throw new PSQLException(
              GT.tr(
                "Private key file \"{0}\" has insecure permissions. "
                  + "Non-owner principal \"{1}\" has read access.",
                keyPath.toString(),
                principalName
              ),
              PSQLState.CONNECTION_FAILURE
            )
          }
        }
      }
      true
    } catch {
      case e: UnsupportedOperationException => false
      case e: IOException =>
        throw new PSQLException(
          GT.tr("Could not read ACL permissions for private key file \"{0}\"", keyPath.toString()),
          PSQLState.CONNECTION_FAILURE,
          e
        )
    }
  }
}
