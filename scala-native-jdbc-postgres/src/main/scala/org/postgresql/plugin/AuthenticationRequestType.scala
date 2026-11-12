/*
 * Copyright (c) 2021, PostgreSQL Global Development Group
 * See the LICENSE file in the project root for more information.
 */

package org.postgresql.plugin

enum AuthenticationRequestType
    extends java.lang.Enum[AuthenticationRequestType] {
  case CLEARTEXT_PASSWORD, GSS, MD5_PASSWORD, SASL
}
