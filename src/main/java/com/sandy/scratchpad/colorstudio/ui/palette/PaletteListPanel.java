package com.sandy.scratchpad.colorstudio.ui.palette;

import com.formdev.flatlaf.FlatClientProperties ;
import com.sandy.scratchpad.colorstudio.colorwheel.palette.PaletteColor ;
import com.sandy.scratchpad.colorstudio.core.palette.ColorRef ;
import com.sandy.scratchpad.colorstudio.core.palette.CustomPalette ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings.PaletteSort ;
import com.sandy.scratchpad.colorstudio.model.event.ModelEvent ;
import com.sandy.scratchpad.colorstudio.ui.common.PlaceholderBody ;
import com.sandy.scratchpad.colorstudio.ui.common.SectionPanel ;

import javax.swing.BorderFactory ;
import javax.swing.DefaultListModel ;
import javax.swing.DropMode ;
import javax.swing.JComboBox ;
import javax.swing.JComponent ;
import javax.swing.JLabel ;
import javax.swing.JList ;
import javax.swing.JPanel ;
import javax.swing.JScrollPane ;
import javax.swing.KeyStroke ;
import javax.swing.ListSelectionModel ;
import javax.swing.TransferHandler ;
import java.awt.BorderLayout ;
import java.awt.CardLayout ;
import java.awt.Point ;
import java.awt.Rectangle ;
import java.awt.datatransfer.DataFlavor ;
import java.awt.datatransfer.StringSelection ;
import java.awt.datatransfer.Transferable ;
import java.awt.event.ActionEvent ;
import java.awt.event.KeyEvent ;
import java.awt.event.MouseAdapter ;
import java.awt.event.MouseEvent ;
import java.util.ArrayList ;
import java.util.Comparator ;
import java.util.List ;

/**
 * Column 3: the custom palette. Rows can be sorted by θ, r or the order they
 * were added; in "added" order they can be dragged to reorder. Click a row
 * to select the colour everywhere; × or Delete removes it.
 */
public class PaletteListPanel extends SectionPanel {

    private static final String EMPTY = "empty" ;
    private static final String LIST  = "list" ;

    private final StudioModel             model ;
    private final DefaultListModel<ColorRef> rows = new DefaultListModel<>() ;
    private final JList<ColorRef>          list = new JList<>( rows ) ;
    private final JComboBox<PaletteSort>   sort = new JComboBox<>( PaletteSort.values() ) ;
    private final JLabel                   file = new JLabel() ;
    private final CardLayout               cards = new CardLayout() ;
    private final JPanel                   cardPanel = new JPanel( cards ) ;

    /** True while the list is being set from the model, so its listeners don't write back. */
    private boolean syncing ;

    public PaletteListPanel( StudioModel model ) {
        super( "Custom palette" ) ;
        this.model = model ;

        JLabel sortLabel = new JLabel( "Sort:" ) ;
        sortLabel.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        addHeaderControl( sortLabel ) ;
        addHeaderControl( sort ) ;
        sort.addActionListener( e -> {
            if( !syncing ) model.setView( model.getView().withPaletteSort( (PaletteSort) sort.getSelectedItem() ) ) ;
        } ) ;

        file.putClientProperty( FlatClientProperties.STYLE_CLASS, "small" ) ;
        file.setBorder( BorderFactory.createEmptyBorder( 6, 10, 6, 10 ) ) ;

        configureList() ;
        JScrollPane scroll = new JScrollPane( list ) ;
        scroll.setBorder( null ) ;
        cardPanel.add( new PlaceholderBody( "<html><center>Select a colour and use<br>“Add to palette” in the inspector</center></html>" ), EMPTY ) ;
        cardPanel.add( scroll, LIST ) ;

        JPanel body = new JPanel( new BorderLayout() ) ;
        body.add( file,      BorderLayout.NORTH ) ;
        body.add( cardPanel, BorderLayout.CENTER ) ;
        setBody( body ) ;

        rebuild() ;
        showDocument( model.getPaletteName(), model.getPaletteFile(), model.isPaletteDirty() ) ;

        model.addListener( e -> {
            if( e instanceof ModelEvent.PaletteChanged || e instanceof ModelEvent.SupplyLoaded ) rebuild() ;
            else if( e instanceof ModelEvent.ViewChanged ) rebuild() ;
            else if( e instanceof ModelEvent.SelectionChanged ) syncSelection() ;
            else if( e instanceof ModelEvent.PaletteDocumentChanged d ) showDocument( d.name(), d.file(), d.dirty() ) ;
        } ) ;
    }

    // ---------------- List setup ----------------

    private void configureList() {
        list.setCellRenderer( new PaletteCellRenderer( model ) ) ;
        list.setSelectionMode( ListSelectionModel.SINGLE_SELECTION ) ;

        list.addListSelectionListener( e -> {
            if( syncing || e.getValueIsAdjusting() ) return ;
            ColorRef ref = list.getSelectedValue() ;
            if( ref != null ) model.setSelection( ref.id() ) ;
        } ) ;

        // The × at the end of a row removes it
        list.addMouseListener( new MouseAdapter() {
            @Override
            public void mouseClicked( MouseEvent e ) {
                int i = rowAt( e.getPoint() ) ;
                if( i >= 0 && e.getX() >= list.getWidth() - PaletteCellRenderer.REMOVE_ZONE ) {
                    model.removeFromPalette( rows.get( i ) ) ;
                }
            }
        } ) ;

        // Delete / Backspace removes the selected row
        for( int key : new int[]{ KeyEvent.VK_DELETE, KeyEvent.VK_BACK_SPACE } ) {
            list.getInputMap( JComponent.WHEN_FOCUSED ).put( KeyStroke.getKeyStroke( key, 0 ), "removeSelected" ) ;
        }
        list.getActionMap().put( "removeSelected", new javax.swing.AbstractAction() {
            @Override
            public void actionPerformed( ActionEvent e ) {
                ColorRef ref = list.getSelectedValue() ;
                if( ref != null ) model.removeFromPalette( ref ) ;
            }
        } ) ;

        // Drag to reorder, only in "added" order (the order that is stored)
        list.setDragEnabled( true ) ;
        list.setDropMode( DropMode.INSERT ) ;
        list.setTransferHandler( new ReorderHandler() ) ;
    }

    /** Row under the point, or -1 if the point is below the last row. */
    private int rowAt( Point p ) {
        int i = list.locationToIndex( p ) ;
        if( i < 0 ) return -1 ;
        Rectangle r = list.getCellBounds( i, i ) ;
        return r != null && r.contains( p ) ? i : -1 ;
    }

    // ---------------- Model -> view ----------------

    private void rebuild() {
        syncing = true ;
        try {
            PaletteSort order = model.getView().paletteSort() ;
            sort.setSelectedItem( order ) ;

            rows.clear() ;
            for( ColorRef ref : sorted( model.getPalette(), order ) ) rows.addElement( ref ) ;

            CustomPalette p = model.getPalette() ;
            setSubtitle( p.size() + ( p.size() == 1 ? " colour" : " colours" ) + " (" + p.mixCount() + " mixes)" ) ;
            cards.show( cardPanel, rows.isEmpty() ? EMPTY : LIST ) ;
        }
        finally {
            syncing = false ;
        }
        syncSelection() ;
    }

    private void syncSelection() {
        syncing = true ;
        try {
            String id = model.getSelection() ;
            int index = -1 ;
            for( int i = 0; i < rows.size(); i++ ) {
                if( rows.get( i ).id().equals( id ) ) index = i ;
            }
            if( index >= 0 ) {
                list.setSelectedIndex( index ) ;
                list.ensureIndexIsVisible( index ) ;
            }
            else {
                list.clearSelection() ;
            }
        }
        finally {
            syncing = false ;
        }
    }

    /** The palette's file name (or "not saved yet"), plus "unsaved" when it has changes. */
    private void showDocument( String name, java.io.File f, boolean dirty ) {
        String text = f != null ? f.getName() : name + " · not saved yet" ;
        file.setText( dirty && f != null ? text + " · unsaved" : text ) ;
        file.setToolTipText( f != null ? f.getAbsolutePath() : null ) ;
    }

    private List<ColorRef> sorted( CustomPalette palette, PaletteSort order ) {
        List<ColorRef> refs = new ArrayList<>( palette.members() ) ;
        if( order == PaletteSort.THETA ) {
            refs.sort( Comparator.comparingDouble( r -> paint( r ).map( PaletteColor::getTheta ).orElse( 999.0 ) ) ) ;
        }
        else if( order == PaletteSort.R ) {
            refs.sort( Comparator.comparingDouble( r -> -paint( r ).map( PaletteColor::getR ).orElse( -1.0 ) ) ) ;
        }
        return refs ;
    }

    private java.util.Optional<PaletteColor> paint( ColorRef ref ) {
        return ref instanceof ColorRef.PaintRef p ? model.findPaint( p.name() ) : java.util.Optional.empty() ;
    }

    // ---------------- Drag to reorder ----------------

    /** Moves a row within the list. The payload is the source row index. */
    private class ReorderHandler extends TransferHandler {

        @Override
        public int getSourceActions( JComponent c ) {
            return model.getView().paletteSort() == PaletteSort.ADDED ? MOVE : NONE ;
        }

        @Override
        protected Transferable createTransferable( JComponent c ) {
            return new StringSelection( Integer.toString( list.getSelectedIndex() ) ) ;
        }

        @Override
        public boolean canImport( TransferSupport support ) {
            return support.isDrop()
                && model.getView().paletteSort() == PaletteSort.ADDED
                && support.isDataFlavorSupported( DataFlavor.stringFlavor ) ;
        }

        @Override
        public boolean importData( TransferSupport support ) {
            if( !canImport( support ) ) return false ;
            try {
                int from = Integer.parseInt( (String) support.getTransferable().getTransferData( DataFlavor.stringFlavor ) ) ;
                int to   = ( (JList.DropLocation) support.getDropLocation() ).getIndex() ;
                if( to > from ) to-- ;              // Removing the row first shifts the later ones up
                if( to != from ) model.movePaletteMember( from, to ) ;
                return true ;
            }
            catch( Exception e ) {
                return false ;
            }
        }
    }
}
