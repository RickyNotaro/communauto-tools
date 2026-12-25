package com.communauto.tools.autobook;

import java.util.Comparator;
import java.util.List;
import java.util.stream.Collectors;

/** What the user asked to book: any vehicle of this type within the radius. */
record SearchArea(double latitude, double longitude, int radius, Fuel fuel) {

    enum Fuel {
        ALL,
        ELECTRIC,
        GAS;

        static Fuel parse(String value) {
            if ("electric".equals(value)) return ELECTRIC;
            if ("gas".equals(value)) return GAS;
            return ALL;
        }
    }

    double distanceTo(Vehicle vehicle) {
        return vehicle.distanceTo(latitude, longitude);
    }

    /** Matching vehicles, closest first. */
    List<Vehicle> filter(List<Vehicle> vehicles) {
        return vehicles
            .stream()
            .filter(v -> fuel == Fuel.ALL || v.electric() == (fuel == Fuel.ELECTRIC))
            .filter(v -> distanceTo(v) <= radius)
            .sorted(Comparator.comparingDouble(this::distanceTo))
            .collect(Collectors.toList());
    }
}
