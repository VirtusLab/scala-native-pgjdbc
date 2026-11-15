/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.scram.common

import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Parse and write GS2 Attribute-Value pairs.
  */
private[common] final class Gs2AttributeValue(
    attribute: Gs2Attributes,
    value: String
) extends AbstractCharAttributeValue[Gs2Attributes](attribute, value) {

  if (attribute.isRequiredValue()) {
    checkNotNull(value, "value")
  }

}

private[common] object Gs2AttributeValue {

  /** Parses a potential Gs2AttributeValue String.
    *
    * @param value
    *   The string that contains the Attribute-Value pair (where value is
    *   optional).
    * @return
    *   The parsed class, or null if the String was null.
    * @throws IllegalArgumentException
    *   If the String is an invalid Gs2AttributeValue
    */
  def parse(value: String): Gs2AttributeValue = {
    if (
      value.isEmpty() || value
        .length() == 2 || (value.length() > 2 && value.charAt(1) != '=')
    ) {
      throw new IllegalArgumentException("Invalid Gs2AttributeValue")
    }

    val byChar = Gs2Attributes.byChar(value.charAt(0))
    val v = if (value.length() > 2) value.substring(2) else null
    new Gs2AttributeValue(byChar, v)
  }

}
