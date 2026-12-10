package com.sandy.scratchpad.colorstudio.ui.image.tools;

import com.sandy.scratchpad.colorstudio.ui.image.ImageCanvas ;

import java.awt.Cursor ;
import java.awt.event.MouseEvent ;

/**
 * What the left mouse button does on the image. One tool is active at a time;
 * the canvas passes it the mouse events (the middle button always pans, and
 * the wheel always scrolls or, with Ctrl / Cmd, zooms).
 */
public interface CanvasTool {

    String name() ;

    String tooltip() ;

    Cursor cursor() ;

    default void pressed( ImageCanvas canvas, MouseEvent e )  {}
    default void dragged( ImageCanvas canvas, MouseEvent e )  {}
    default void released( ImageCanvas canvas, MouseEvent e ) {}
}
