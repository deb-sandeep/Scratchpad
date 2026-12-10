package com.sandy.scratchpad.colorstudio.ui.mixing;

import com.sandy.scratchpad.colorstudio.ui.common.PlaceholderBody ;
import com.sandy.scratchpad.colorstudio.ui.common.SectionPanel ;

/**
 * Column 2, bottom: target strip, ingredient rows, proportion bar and result block. Built in M4–M5.
 */
public class MixingPanel extends SectionPanel {

    public MixingPanel() {
        super( "Mixing" ) ;
        setBody( new PlaceholderBody( "Mixing — M4" ) ) ;
    }
}
