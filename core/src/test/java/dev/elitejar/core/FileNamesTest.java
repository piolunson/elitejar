package dev.elitejar.core;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;

class FileNamesTest {

    @Test
    void keepsTheNameWhenItIsFree() {
        assertEquals("mod-obf.jar", FileNames.freeName("mod-obf.jar", Set.of()));
        assertEquals("mod-obf.jar", FileNames.freeName("mod-obf.jar", List.of("other.jar")));
    }

    @Test
    void prefixesTwoWhenTheNameIsTaken() {
        assertEquals("2mod-obf.jar", FileNames.freeName("mod-obf.jar", Set.of("mod-obf.jar")));
    }

    @Test
    void walksUpUntilAFreeNumberIsFound() {
        assertEquals("4mod-obf.jar", FileNames.freeName("mod-obf.jar",
                Set.of("mod-obf.jar", "2mod-obf.jar", "3mod-obf.jar")));
    }

    @Test
    void numberingWorksForMappingsToo() {
        assertEquals("2mod-obf.mapping.txt",
                FileNames.freeName("mod-obf.mapping.txt", Set.of("mod-obf.mapping.txt")));
    }
}
