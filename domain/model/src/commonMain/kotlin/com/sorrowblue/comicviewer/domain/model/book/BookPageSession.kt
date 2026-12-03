/*
 * Copyright 2026 SorrowBlue. See LICENSE for details.
 */

package com.sorrowblue.comicviewer.domain.model.book

/**
 * Reference-counted lease handle that keeps a book's underlying archive or document reader
 * warm in the infrastructure pool while the reading screen is active.
 *
 * This handle exposes no underlying I/O or network objects and must never be passed into UI state
 * or image request models; closing it simply releases the caller's lease count.
 */
fun interface BookPageSession : AutoCloseable
