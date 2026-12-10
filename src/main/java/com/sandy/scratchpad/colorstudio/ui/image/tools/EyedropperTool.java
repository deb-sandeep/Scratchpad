package com.sandy.scratchpad.colorstudio.ui.image.tools;

import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.ui.image.ImageCanvas ;

import java.awt.Cursor ;
import java.awt.Point ;
import java.awt.event.MouseEvent ;

/** Click or drag to read the colour under the pointer (a 5×5 average). */
public class EyedropperTool implements CanvasTool {

    private final StudioModel model ;

    public EyedropperTool( StudioModel model ) {
        this.model = model ;
    }

    @Override public String name()    { return "Pick" ; }
    @Override public String tooltip() { return "Eyedropper: click or drag to sample the colour (5×5 pixel average)" ; }
    @Override public Cursor cursor()  { return Cursor.getPredefinedCursor( Cursor.CROSSHAIR_CURSOR ) ; }

    @Override
    public void pressed( ImageCanvas canvas, MouseEvent e ) {
        sample( canvas, e ) ;
    }

    @Override
    public void dragged( ImageCanvas canvas, MouseEvent e ) {
        sample( canvas, e ) ;
    }

    private void sample( ImageCanvas canvas, MouseEvent e ) {
        Point p = canvas.toImage( e.getPoint() ) ;
        if( p != null ) model.sampleImage( p.x, p.y ) ;
    }
}
