package com.sandy.scratchpad.colorstudio.ui.image.tools;

import com.sandy.scratchpad.colorstudio.ui.image.ImageCanvas ;

import javax.swing.JComponent ;
import java.awt.Cursor ;
import java.awt.event.MouseEvent ;

/**
 * What the left mouse button does on the image. One tool is active at a time;
 * the canvas passes it the mouse events (the middle button and Shift + left
 * drag always pan, so a tool never sees them, and
 * the wheel always scrolls or, with Ctrl / Cmd, zooms).
 *
 * A tool may have settings: its {@link #optionsBar()} is shown as a
 * secondary toolbar, a narrow column to the right of the tool rail, while
 * it is active.
 */
public interface CanvasTool {

    String name() ;

    String tooltip() ;

    Cursor cursor() ;

    /** The tool's own toolbar, laid out as a narrow vertical column beside the tool rail while it is active; null for none. */
    default JComponent optionsBar() { return null ; }

    default void pressed( ImageCanvas canvas, MouseEvent e )  {}
    default void dragged( ImageCanvas canvas, MouseEvent e )  {}
    default void released( ImageCanvas canvas, MouseEvent e ) {}
    /** The pointer moved with no button down (e.g. to change the cursor over something grabbable). */
    default void moved( ImageCanvas canvas, MouseEvent e )    {}
}
