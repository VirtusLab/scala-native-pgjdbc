/*
 * Copyright (c) 2017 OnGres, Inc.
 * SPDX-License-Identifier: BSD-2-Clause
 */

package com.ongres.scram.common

/** Basic implementation of the StringWritable interface, that overrides the
  * toString() method.
  */
private[common] abstract class AbstractScramMessage extends StringWritable {

  /** String representation of the SCRAM message.
    */
  final override def toString(): String = {
    writeTo(new java.lang.StringBuilder(48)).toString()
  }

}
