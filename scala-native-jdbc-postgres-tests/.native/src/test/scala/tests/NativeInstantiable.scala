/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package tests

/** Scala Native's annotation for classes instantiated by name; the JVM needs none. */
type NativeInstantiable = scala.scalanative.reflect.annotation.EnableReflectiveInstantiation
