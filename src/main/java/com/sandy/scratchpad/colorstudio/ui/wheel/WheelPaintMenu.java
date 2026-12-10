package com.sandy.scratchpad.colorstudio.ui.wheel;

import com.sandy.scratchpad.colorstudio.colorwheel.HueFamily ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.ui.StudioActions ;

import javax.swing.Action ;
import javax.swing.JComponent ;
import javax.swing.JMenuItem ;
import javax.swing.JPopupMenu ;
import java.awt.Toolkit ;
import java.awt.datatransfer.StringSelection ;

/**
 * What can be done to one paint on the wheel: the right-click menu, and
 * the Ctrl-click / Ctrl-Shift-click shortcuts. Every gesture first selects
 * the paint, so the inspector shows what was acted on.
 */
class WheelPaintMenu {

    private final StudioModel   model ;
    private final StudioActions actions ;

    WheelPaintMenu( StudioModel model, StudioActions actions ) {
        this.model   = model ;
        this.actions = actions ;
    }

    /** Ctrl-click: add to the custom palette (nothing happens if it is already there). */
    void addToPalette( PaletteColor c ) {
        model.setSelection( c.getName() ) ;
        model.addToPalette( ColorRef.of( c.getName() ) ) ;
    }

    /** Ctrl-Shift-click: add to the mixing pane (beeps until mixing exists, in M4). */
    void addToMix( PaletteColor c ) {
        model.setSelection( c.getName() ) ;
        Action mix = actions.get( StudioActions.Id.ADD_TO_MIX ) ;
        if( mix.isEnabled() ) mix.actionPerformed( null ) ;
        else                  Toolkit.getDefaultToolkit().beep() ;
    }

    void show( PaletteColor c, JComponent invoker, int x, int y ) {
        model.setSelection( c.getName() ) ;
        ColorRef  ref    = ColorRef.of( c.getName() ) ;
        HueFamily family = HueFamily.of( c.getTheta() ) ;

        JPopupMenu menu = new JPopupMenu() ;
        menu.add( heading( c.getName() + "  ·  " + c.getRgb().toHex() ) ) ;
        menu.addSeparator() ;

        if( model.isInPalette( ref.id() ) ) {
            menu.add( item( "Remove from palette", () -> model.removeFromPalette( ref ) ) ) ;
        }
        else {
            menu.add( item( "Add to palette    (Ctrl-click)", () -> model.addToPalette( ref ) ) ) ;
        }
        JMenuItem mix = item( "Add to mix    (Ctrl-Shift-click)", () -> addToMix( c ) ) ;
        Action mixAction = actions.get( StudioActions.Id.ADD_TO_MIX ) ;
        mix.setEnabled( mixAction.isEnabled() ) ;
        mix.setToolTipText( (String) mixAction.getValue( Action.SHORT_DESCRIPTION ) ) ;
        menu.add( mix ) ;
        menu.addSeparator() ;

        menu.add( item( "Show only " + family.getDisplayName() + " paints",
                         () -> model.setFilter( model.getFilter().withFamily( family ) ) ) ) ;
        menu.addSeparator() ;

        menu.add( item( "Copy hex (" + c.getRgb().toHex() + ")", () -> copy( c.getRgb().toHex() ) ) ) ;
        menu.add( item( "Copy name", () -> copy( c.getName() ) ) ) ;

        menu.show( invoker, x, y ) ;
    }

    private static JMenuItem heading( String text ) {
        JMenuItem h = new JMenuItem( text ) ;
        h.setEnabled( false ) ;
        return h ;
    }

    private static JMenuItem item( String text, Runnable run ) {
        JMenuItem i = new JMenuItem( text ) ;
        i.addActionListener( e -> run.run() ) ;
        return i ;
    }

    private static void copy( String text ) {
        StringSelection s = new StringSelection( text ) ;
        Toolkit.getDefaultToolkit().getSystemClipboard().setContents( s, s ) ;
    }
}
