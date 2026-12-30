/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.crypto

import java.security.Key

import javax.security.auth.Destroyable

/** JDK-shaped `javax.crypto.SecretKey` for Scala Native (missing from javalib).
  * A secret (symmetric) key; groups and provides type safety for all secret key
  * interfaces.
  */
trait SecretKey extends Key with Destroyable
