/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.scram.common

import com.ongres.scram.common.util.Preconditions.checkNotNull

/** Construct and write generic CharAttribute-Value pairs.
  *
  * <p>Concrete sub-classes should also provide a static parse(String) creation
  * method.
  */
private[common] abstract class AbstractCharAttributeValue[
    T <: CharSupplier
] protected (
    charAttribute0: T,
    value0: String
) extends StringWritable {

  if (null != value0 && value0.isEmpty()) {
    throw new IllegalArgumentException(
      "Value should be either null or non-empty"
    )
  }
  private val charAttribute: Char =
    checkNotNull(charAttribute0, "attribute").getChar()
  private val value: String = value0

  final def getChar(): Char = {
    charAttribute
  }

  def getValue(): String = {
    value
  }

  override private[common] def writeTo(
      sb: java.lang.StringBuilder
  ): java.lang.StringBuilder = {
    sb.append(charAttribute)
    if (null != value) {
      sb.append('=').append(value)
    }
    sb
  }

}
