/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.scram.common

import com.ongres.scram.common.exception.ScramParseException
import com.ongres.scram.common.util.Preconditions.castNonNull
import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Parse and write SCRAM Attribute-Value pairs.
  */
private[common] class ScramAttributeValue(
    attribute: ScramAttributes,
    value: String
) extends AbstractCharAttributeValue[ScramAttributes](
      attribute,
      checkNotNull(value, "value")
    ) {

  final override def getValue(): String = {
    castNonNull(super.getValue())
  }

}

private[common] object ScramAttributeValue {

  /** Parses a potential ScramAttributeValue String.
    *
    * @param value
    *   The string that contains the Attribute-Value pair.
    * @return
    *   The parsed class
    * @throws ScramParseException
    *   If the argument is empty or an invalid Attribute-Value
    */
  @throws[ScramParseException]
  def parse(value: String): ScramAttributeValue = {
    if (value == null || value.length() < 3 || value.charAt(1) != '=') {
      throw new ScramParseException(
        "Invalid ScramAttributeValue '" + value + "'"
      )
    }
    new ScramAttributeValue(
      ScramAttributes.byChar(value.charAt(0)),
      value.substring(2)
    )
  }

}
