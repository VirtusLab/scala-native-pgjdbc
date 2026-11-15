/*
 * Copyright (c) 2026, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package javax.crypto

import java.security.Key

import javax.security.auth.Destroyable

/** JDK-shaped `javax.crypto.SecretKey` for Scala Native (missing from javalib).
  * A secret (symmetric) key; groups and provides type safety for all secret key
  * interfaces.
  */
trait SecretKey extends Key with Destroyable
