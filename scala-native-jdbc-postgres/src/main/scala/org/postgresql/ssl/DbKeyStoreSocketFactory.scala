/*
 * Copyright (c) 2004, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. pgjdbc's license (BSD-2-Clause) is in LICENSE-pgjdbc.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package org.postgresql.ssl

import java.io.{FileNotFoundException, IOException, InputStream}
import java.security.{GeneralSecurityException, KeyStore}
import javax.net.ssl.{KeyManagerFactory, SSLContext, TrustManagerFactory}

// Scala Native: pgjdbc instantiates subclasses by name (sslfactory). The annotation is inherited from
// javax.net.SocketFactory, but Scala Native's compiler plugin did not always see it this far down the
// hierarchy, and subclasses lost their registration (docs/SSL.md 10.3); repeating it here keeps them.
@scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
abstract class DbKeyStoreSocketFactory @throws[DbKeyStoreSocketFactory.DbKeyStoreSocketException] ()
    extends WrappedFactory {

  /*
   * Populate the WrappedFactory member factory with an SSL Socket Factory that uses the JKS
   * keystore provided by getKeyStorePassword() and getKeyStoreStream(). A subclass only needs to
   * implement these two methods. The key store will be used both for selecting a private key
   * certificate to send to the server, as well as checking the server's certificate against a set
   * of trusted CAs.
   */
  locally {
    var keys: KeyStore = null
    var password: Array[Char] = null
    try {
      keys = KeyStore.getInstance("JKS")
      // Call of the sub-class method during object initialization is generally a bad idea
      // Currently we suppress it with method.invocation
      password = getKeyStorePassword()
      keys.load(getKeyStoreStream(), password)
    } catch {
      case gse: GeneralSecurityException =>
        throw new DbKeyStoreSocketFactory.DbKeyStoreSocketException(
          "Failed to load keystore: " + gse.getMessage()
        )
      case fnfe: FileNotFoundException =>
        throw new DbKeyStoreSocketFactory.DbKeyStoreSocketException(
          "Failed to find keystore file." + fnfe.getMessage()
        )
      case ioe: IOException =>
        throw new DbKeyStoreSocketFactory.DbKeyStoreSocketException(
          "Failed to read keystore file: " + ioe.getMessage()
        )
    }
    try {
      val keyfact = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm())
      keyfact.init(keys, password)

      val trustfact = TrustManagerFactory.getInstance(TrustManagerFactory.getDefaultAlgorithm())
      trustfact.init(keys)

      val ctx = SSLContext.getInstance("SSL")
      ctx.init(keyfact.getKeyManagers(), trustfact.getTrustManagers(), null)
      factory = ctx.getSocketFactory()
    } catch {
      case gse: GeneralSecurityException =>
        throw new DbKeyStoreSocketFactory.DbKeyStoreSocketException(
          "Failed to set up database socket factory: " + gse.getMessage()
        )
    }
  }

  def getKeyStorePassword(): Array[Char]

  def getKeyStoreStream(): InputStream
}

object DbKeyStoreSocketFactory {
  class DbKeyStoreSocketException(message: String) extends Exception(message)
}
