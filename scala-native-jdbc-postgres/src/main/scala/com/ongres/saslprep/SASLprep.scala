/*
 * Copyright (c) 2019 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.saslprep

import java.util.EnumSet
import java.util.Set

import com.ongres.stringprep.Option
import com.ongres.stringprep.Profile
import com.ongres.stringprep.ProfileName
import com.ongres.stringprep.Tables

/** SASLprep: Stringprep Profile for User Names and Passwords.
  *
  * <p>The use of simple user names and passwords in authentication and
  * authorization is pervasive on the Internet. To increase the likelihood that
  * user name and password input and comparison work in ways that make sense for
  * typical users throughout the world, this document defines rules for
  * preparing internationalized user names and passwords for comparison. For
  * simplicity and implementation ease, a single algorithm is defined for both
  * user names and passwords.
  */
@ProfileName("SASLprep")
final class SASLprep() extends Profile {

  /** Construct an instance of the {@code SASLprep} profile.
    */
  private val saslprepProfile: Set[Option] = EnumSet.of(
    Option.ADDITIONAL_MAPPING, // [StringPrep, C.1.2]
    Option.MAP_TO_NOTHING, // [StringPrep, B.1]
    Option.NORMALIZE_KC, // Normalization form KC
    Option.FORBID_NON_ASCII_SPACES, // [StringPrep, C.1.2]
    Option.FORBID_ASCII_CONTROL, // [StringPrep, C.2.1]
    Option.FORBID_NON_ASCII_CONTROL, // [StringPrep, C.2.2]
    Option.FORBID_PRIVATE_USE, // [StringPrep, C.3]
    Option.FORBID_NON_CHARACTER, // [StringPrep, C.4]
    Option.FORBID_SURROGATE, // [StringPrep, C.5]
    Option.FORBID_INAPPROPRIATE_FOR_PLAIN_TEXT, // [StringPrep, C.6]
    Option.FORBID_INAPPROPRIATE_FOR_CANON_REP, // [StringPrep, C.7]
    Option.FORBID_CHANGE_DISPLAY_AND_DEPRECATED, // [StringPrep, C.8]
    Option.FORBID_TAGGING, // [StringPrep, C.9]
    Option.CHECK_BIDI
  ) // Bidirectional Characters

  override def profile(): Set[Option] = {
    saslprepProfile
  }

  /** Non-ASCII space characters that can be mapped to SPACE (U+0020).
    */
  override def additionalMappingTable(codePoint: Int): Array[Int] = {
    // - non-ASCII space characters [StringPrep, C.1.2] that can be
    // mapped to SPACE (U+0020)
    if (Tables.prohibitionNonAsciiSpace(codePoint)) {
      Array[Int](0x0020)
    } else {
      Array[Int](codePoint)
    }
  }

}
