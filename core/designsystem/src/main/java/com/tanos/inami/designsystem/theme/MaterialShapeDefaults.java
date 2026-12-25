package com.tanos.inami.designsystem.theme;

import androidx.compose.material3.ButtonShapes;
import androidx.compose.material3.IconButtonShapes;
import androidx.compose.material3.IconToggleButtonShapes;
import androidx.compose.material3.Shapes;
import androidx.compose.material3.ToggleButtonShapes;

/**
 * Material's buttons are pills whatever the theme's shapes say, but every {@code ButtonDefaults.shapes()} asks the theme's
 * {@link Shapes} for a remembered set first. Filling that set here reshapes all buttons at once instead of at each of
 * their hundreds of call sites. The setters are internal to Material and only reachable from Java; a Material update that
 * drops them breaks the build here, not the app.
 */
final class MaterialShapeDefaults {
    private MaterialShapeDefaults() {}

    static void fill(
            Shapes shapes,
            ButtonShapes button,
            ToggleButtonShapes toggle,
            IconButtonShapes icon,
            IconToggleButtonShapes iconToggle) {
        shapes.setDefaultButtonShapesCached$androidx_compose_material3_material3(button);
        shapes.setDefaultToggleButtonShapesCached$androidx_compose_material3_material3(toggle);
        shapes.setDefaultIconButtonShapesCached$androidx_compose_material3_material3(icon);
        shapes.setDefaultIconToggleButtonShapesCached$androidx_compose_material3_material3(iconToggle);
    }
}
