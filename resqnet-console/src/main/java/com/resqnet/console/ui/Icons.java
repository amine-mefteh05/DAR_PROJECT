package com.resqnet.console.ui;

import com.resqnet.common.model.EventLevel;
import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.TeamType;
import org.kordamp.ikonli.Ikon;
import org.kordamp.ikonli.materialdesign2.MaterialDesignA;
import org.kordamp.ikonli.materialdesign2.MaterialDesignB;
import org.kordamp.ikonli.materialdesign2.MaterialDesignC;
import org.kordamp.ikonli.materialdesign2.MaterialDesignF;
import org.kordamp.ikonli.materialdesign2.MaterialDesignH;
import org.kordamp.ikonli.materialdesign2.MaterialDesignI;
import org.kordamp.ikonli.materialdesign2.MaterialDesignL;
import org.kordamp.ikonli.materialdesign2.MaterialDesignP;
import org.kordamp.ikonli.materialdesign2.MaterialDesignW;

/** Domain-specific icon vocabulary (Material Design Icons through Ikonli). */
public final class Icons {

    private Icons() {
    }

    public static Ikon category(IncidentCategory category) {
        return switch (category) {
            case FIRE -> MaterialDesignF.FIRE;
            case ROAD_ACCIDENT -> MaterialDesignC.CAR_EMERGENCY;
            case FLOOD -> MaterialDesignH.HOME_FLOOD;
            case NATURAL_DISASTER -> MaterialDesignW.WEATHER_LIGHTNING_RAINY;
            case MEDICAL_EMERGENCY -> MaterialDesignH.HEART_PULSE;
            case HAZMAT -> MaterialDesignB.BIOHAZARD;
            case OTHER -> MaterialDesignA.ALERT_CIRCLE_OUTLINE;
        };
    }

    public static Ikon teamType(TeamType type) {
        return switch (type) {
            case FIRE_BRIGADE -> MaterialDesignF.FIRE_TRUCK;
            case AMBULANCE -> MaterialDesignA.AMBULANCE;
            case POLICE -> MaterialDesignP.POLICE_BADGE_OUTLINE;
            case SEARCH_RESCUE -> MaterialDesignL.LIFEBUOY;
            case HAZMAT_UNIT -> MaterialDesignB.BIOHAZARD;
        };
    }

    public static Ikon level(EventLevel level) {
        return switch (level) {
            case CRITICAL -> MaterialDesignA.ALERT_OCTAGON_OUTLINE;
            case WARNING -> MaterialDesignA.ALERT_OUTLINE;
            case INFO -> MaterialDesignI.INFORMATION_OUTLINE;
        };
    }
}
