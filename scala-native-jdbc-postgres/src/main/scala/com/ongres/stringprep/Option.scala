/*
 * Copyright (c) 2021 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

/*
 * Ported to Scala Native by VirtusLab in 2026. OnGres's license (BSD-2-Clause) is in LICENSE-ongres.
 * The changes are Copyright (c) 2026 VirtusLab, SPDX-License-Identifier: Apache-2.0.
 */

package com.ongres.stringprep

/** Options to define a StringPrep profile.
  *
  * @since 2.0
  */
enum Option extends java.lang.Enum[Option] {

  /** B.1 Commonly mapped to nothing
    */
  case MAP_TO_NOTHING

  /** Any additional mapping tables specific to the profile.
    */
  case ADDITIONAL_MAPPING

  /** B.2 Mapping for case-folding used with NFKC.
    */
  case CASE_FOLD_NFKC

  /** B.3 Mapping for case-folding used with no normalization.
    */
  case CASE_FOLD_NO_NORMALIZATION

  /** Unicode normalization with form KC.
    */
  case NORMALIZE_KC

  /** Bidirectional tables.
    */
  case CHECK_BIDI

  /** Any additional characters that are prohibited as output specific to the
    * profile.
    */
  case FORBID_ADDITIONAL_CHARACTERS

  /** C.1.1 ASCII space characters
    */
  case FORBID_ASCII_SPACES

  /** C.1.2 Non-ASCII space characters
    */
  case FORBID_NON_ASCII_SPACES

  /** C.2.1 ASCII control characters
    */
  case FORBID_ASCII_CONTROL

  /** C.2.2 Non-ASCII control characters
    */
  case FORBID_NON_ASCII_CONTROL

  /** C.3 Private use
    */
  case FORBID_PRIVATE_USE

  /** C.4 Non-character code points.
    */
  case FORBID_NON_CHARACTER

  /** C.5 Surrogate codes.
    */
  case FORBID_SURROGATE

  /** C.6 Inappropriate for plain text.
    */
  case FORBID_INAPPROPRIATE_FOR_PLAIN_TEXT

  /** C.7 Inappropriate for canonical representation
    */
  case FORBID_INAPPROPRIATE_FOR_CANON_REP

  /** C.8 Change display properties or are deprecated
    */
  case FORBID_CHANGE_DISPLAY_AND_DEPRECATED

  /** C.9 Tagging characters
    */
  case FORBID_TAGGING

}
