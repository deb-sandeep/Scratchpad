package com.sandy.scratchpad.colorstudio.ui.wheel.layers;

import com.sandy.scratchpad.colorstudio.colorwheel.WheelGeometry ;
import com.sandy.scratchpad.colorstudio.colorwheel.layers.Layer ;
import com.sandy.scratchpad.colorstudio.model.StudioModel ;
import com.sandy.scratchpad.colorstudio.model.ViewSettings ;
import com.sandy.scratchpad.colorstudio.ui.wheel.WheelFillCache ;

import java.awt.AlphaComposite ;
import java.awt.Graphics2D ;

/**
 * The continuous colour field, at the chosen strength. "Gamut fill" draws
 * the hue anchors only inside the palette's achievable gamut. The image comes
 * from {@link WheelFillCache}, which renders it in the background; until a
 * fresh one is ready the previous image is stretched to fit.
 */
public class WheelFillLayer implements Layer {

    private final StudioModel    model ;
    private final WheelFillCache cache ;

    public WheelFillLayer( StudioModel model, WheelFillCache cache ) {
        this.model = model ;
        this.cache = cache ;
    }

    @Override
    public String getName() {
        return "Fill" ;
    }

    @Override
    public void render( Graphics2D g, WheelGeometry geo ) {
        ViewSettings view = model.getView() ;
        if( view.fillMode() == ViewSettings.FillMode.OFF ) return ;

        // Gamut fill is the hue-anchor image clipped to the gamut, so it shares that image
        boolean gamutOnly = view.fillMode() == ViewSettings.FillMode.GAMUT ;
        if( gamutOnly ) {
            if( model.getGamut().cornerCount() < 3 ) return ;   // no area to fill
            g.clip( GamutLayer.path( model.getGamut(), geo ) ) ;
        }
        ViewSettings.FillMode imageMode = gamutOnly ? ViewSettings.FillMode.HUE_ANCHORS : view.fillMode() ;

        WheelFillCache.Rendered fill = cache.get( geo, imageMode, model.getSupply() ) ;
        if( fill == null ) return ;

        // Map the image's wheel onto the current wheel (identity once the cache is fresh)
        double scale = geo.getWheelRadiusPx() / fill.geometry().getWheelRadiusPx() ;
        double dx    = geo.getCenterX() - fill.geometry().getCenterX() * scale ;
        double dy    = geo.getCenterY() - fill.geometry().getCenterY() * scale ;

        g.setComposite( AlphaComposite.getInstance( AlphaComposite.SRC_OVER, (float) view.fillStrength() ) ) ;
        g.drawImage( fill.image(), (int)Math.round( dx ), (int)Math.round( dy ),
                     (int)Math.round( fill.image().getWidth()  * scale ),
                     (int)Math.round( fill.image().getHeight() * scale ), null ) ;
    }
}
