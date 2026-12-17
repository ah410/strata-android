package com.arceusvault.strata.pdf;

import android.os.ParcelFileDescriptor;
import android.os.Bundle;

// Implemented by PdfRenderService, which runs in an isolated process.
interface IPdfRenderer {
    // Opens a document and returns its page count. The descriptor is the only file the process sees.
    int open(in ParcelFileDescriptor pdf);
    // Renders one page at the given width. Returns "width", "height" and "pixels" (SharedMemory, ARGB_8888).
    Bundle render(int page, int width);
    void close();
}
