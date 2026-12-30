/*
 * Copyright (c) 2021 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.stringprep

import com.ongres.saslprep.SASLprep

private[stringprep] object StringprepLocator {

  /** Platform adaptation (Scala Native): the Java original iterates
    * `ServiceLoader.load(Profile.class)` (providers registered in
    * `META-INF/services/com.ongres.stringprep.Profile`) and matches each
    * provider's runtime `@ProfileName` annotation against `profileName`. Scala
    * Native has no `META-INF/services` scanning (its `ServiceLoader` is a
    * link-time intrinsic configured per build) and no runtime annotations, so
    * the registered providers are listed here explicitly with the names from
    * their `@ProfileName` annotations. The only provider shipped with the
    * library is `SASLprep`
    * (`saslprep-2.2/META-INF/services/com.ongres.stringprep.Profile`). As with
    * `ServiceLoader`, a new provider instance is created on every lookup, and
    * `null` is returned when no provider matches.
    */
  def getProfile(profileName: String): Profile = {
    profileName match {
      case "SASLprep" => new SASLprep()
      case _          => null
    }
  }

}
