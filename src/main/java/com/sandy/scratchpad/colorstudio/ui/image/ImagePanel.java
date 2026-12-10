package com.sandy.scratchpad.colorstudio.ui.image;

import com.sandy.scratchpad.colorstudio.ui.common.PlaceholderBody ;
import com.sandy.scratchpad.colorstudio.ui.common.SectionPanel ;

/**
 * Column 2, top: reference image canvas, tool rail and operations strip. Built in M7–M9.
 */
public class ImagePanel extends SectionPanel {

    public ImagePanel() {
        super( "Image" ) ;
        setBody( new PlaceholderBody( "Reference image — M7" ) ) ;
    }
}
