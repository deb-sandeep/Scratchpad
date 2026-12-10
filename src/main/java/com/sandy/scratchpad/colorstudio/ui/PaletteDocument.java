package com.sandy.scratchpad.colorstudio.ui;

import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;
import com.sandy.scratchpad.colorstudio.io.PaletteFile ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;

import javax.swing.JFileChooser ;
import javax.swing.JOptionPane ;
import javax.swing.filechooser.FileFilter ;
import java.awt.Component ;
import java.io.File ;
import java.io.IOException ;
import java.util.prefs.Preferences ;

/**
 * New / Open / Save / Save As for the custom palette, with the file
 * dialogs and the "unsaved changes" prompt. The model holds the state; this
 * class only talks to the user and to {@link PaletteFile}.
 */
public class PaletteDocument {

    private static final String PREF_LAST_DIR = "paletteDir" ;

    private final StudioModel model ;
    private final Component   parent ;
    private final Preferences prefs = Preferences.userNodeForPackage( PaletteDocument.class ) ;

    public PaletteDocument( StudioModel model, Component parent ) {
        this.model  = model ;
        this.parent = parent ;
    }

    public void newPalette() {
        if( !confirmDiscard() ) return ;
        model.loadPalette( CustomPalette.EMPTY, StudioModel.UNTITLED, null ) ;
    }

    public void open() {
        if( !confirmDiscard() ) return ;

        JFileChooser chooser = chooser( "Open palette" ) ;
        if( chooser.showOpenDialog( parent ) != JFileChooser.APPROVE_OPTION ) return ;
        File file = chooser.getSelectedFile() ;
        rememberDir( file ) ;

        try {
            PaletteFile.Loaded loaded = PaletteFile.read( file, id -> model.findPaint( id ).isPresent() ) ;
            model.loadPalette( loaded.palette(), loaded.name(), file ) ;
            if( !loaded.unknownIds().isEmpty() ) {
                JOptionPane.showMessageDialog( parent,
                        "These colours in " + file.getName() + " could not be loaded and were left out\n"
                        + "(paints not in your supply, or mixes that use them):\n  "
                        + String.join( "\n  ", loaded.unknownIds() ),
                        "Open palette", JOptionPane.WARNING_MESSAGE ) ;
            }
        }
        catch( IOException e ) {
            error( "Could not open the palette", e ) ;
        }
    }

    /** Saves to the current file, or asks for one. @return true if saved */
    public boolean save() {
        File file = model.getPaletteFile() ;
        if( file == null ) return saveAs() ;
        return writeTo( file ) ;
    }

    /** @return true if saved */
    public boolean saveAs() {
        JFileChooser chooser = chooser( "Save palette as" ) ;
        String base = model.getPaletteFile() != null ? model.getPaletteFile().getName()
                                                     : model.getPaletteName() + PaletteFile.EXTENSION ;
        chooser.setSelectedFile( new File( chooser.getCurrentDirectory(), base ) ) ;
        if( chooser.showSaveDialog( parent ) != JFileChooser.APPROVE_OPTION ) return false ;

        File file = PaletteFile.withExtension( chooser.getSelectedFile() ) ;
        rememberDir( file ) ;
        if( file.exists() && !file.equals( model.getPaletteFile() ) ) {
            int answer = JOptionPane.showConfirmDialog( parent,
                    file.getName() + " already exists. Replace it?", "Save palette as",
                    JOptionPane.OK_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE ) ;
            if( answer != JOptionPane.OK_OPTION ) return false ;
        }
        return writeTo( file ) ;
    }

    /**
     * If the palette has unsaved changes, asks Save / Discard / Cancel.
     *
     * @return true if it is fine to go ahead and replace the palette
     */
    public boolean confirmDiscard() {
        if( !model.isPaletteDirty() ) return true ;

        Object[] options = { "Save", "Discard", "Cancel" } ;
        int answer = JOptionPane.showOptionDialog( parent,
                "The palette \"" + model.getPaletteName() + "\" has unsaved changes.",
                "Unsaved changes", JOptionPane.YES_NO_CANCEL_OPTION, JOptionPane.WARNING_MESSAGE,
                null, options, options[0] ) ;
        if( answer == 0 ) return save() ;
        return answer == 1 ;
    }

    // ---------------- Internals ----------------

    private boolean writeTo( File file ) {
        String name = PaletteFile.nameFromFile( file ) ;
        try {
            PaletteFile.write( file, name, model.getPalette() ) ;
            model.paletteSaved( name, file ) ;
            return true ;
        }
        catch( IOException e ) {
            error( "Could not save the palette", e ) ;
            return false ;
        }
    }

    private JFileChooser chooser( String title ) {
        JFileChooser chooser = new JFileChooser( lastDir() ) ;
        chooser.setDialogTitle( title ) ;
        chooser.setFileFilter( new FileFilter() {
            @Override
            public boolean accept( File f ) {
                return f.isDirectory() || f.getName().endsWith( PaletteFile.EXTENSION ) ;
            }

            @Override
            public String getDescription() {
                return "Palettes (*" + PaletteFile.EXTENSION + ")" ;
            }
        } ) ;
        return chooser ;
    }

    private File lastDir() {
        File dir = new File( prefs.get( PREF_LAST_DIR, System.getProperty( "user.home" ) ) ) ;
        return dir.isDirectory() ? dir : new File( System.getProperty( "user.home" ) ) ;
    }

    private void rememberDir( File file ) {
        File dir = file.getAbsoluteFile().getParentFile() ;
        if( dir != null ) prefs.put( PREF_LAST_DIR, dir.getPath() ) ;
    }

    private void error( String what, IOException e ) {
        JOptionPane.showMessageDialog( parent, what + ":\n" + e.getMessage(),
                                       StudioFrame.APP_NAME, JOptionPane.ERROR_MESSAGE ) ;
    }
}
