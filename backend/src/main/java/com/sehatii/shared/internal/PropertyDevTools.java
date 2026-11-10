package com.sehatii.shared.internal;

import com.sehatii.shared.DevTools;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * {@link DevTools} from {@code sehatii.dev-tools}: OFF in the base file and the test profile, OPEN in dev, ADMIN in
 * the demo (log 9.7; guide section 17).
 */
@Component
class PropertyDevTools implements DevTools {

    private final Mode mode;

    PropertyDevTools(@Value("${sehatii.dev-tools:OFF}") Mode mode) {
        this.mode = mode;
    }

    @Override
    public Mode mode() {
        return mode;
    }
}
