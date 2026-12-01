/*
 * Copyright (c) 2026 VirtusLab
 * SPDX-License-Identifier: Apache-2.0
 */

package javax.xml.transform.stream

import javax.xml.transform.{Source, Result}

class StreamSource(reader: java.io.Reader) extends Source
class StreamResult(writer: java.io.Writer) extends Result
