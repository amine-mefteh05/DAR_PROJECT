package com.resqnet.server.distributed.corba;

import static org.assertj.core.api.Assertions.assertThat;

import com.resqnet.common.model.IncidentCategory;
import com.resqnet.common.model.TeamStatus;
import com.resqnet.common.model.TeamType;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

/**
 * The Java enums are mapped to the IDL enums by ordinal: this test proves that every Java constant maps
 * to the IDL enumerator of the same name, so a reordering on either side breaks the build, not production.
 */
class IdlMappingTest {

    @Test
    void incidentCategoriesMatchTheIdlEnumByName() throws Exception {
        assertThat(idlEnumeratorCount(resqnet.decision.IncidentCategory.class)).isEqualTo(IncidentCategory.values().length);
        for (IncidentCategory c : IncidentCategory.values()) {
            assertThat(IdlMapping.toIdl(c)).isSameAs(resqnet.decision.IncidentCategory.class.getField(c.name()).get(null));
        }
    }

    @Test
    void teamTypesMatchTheIdlEnumByName() throws Exception {
        assertThat(idlEnumeratorCount(resqnet.decision.TeamType.class)).isEqualTo(TeamType.values().length);
        for (TeamType t : TeamType.values()) {
            assertThat(IdlMapping.toIdl(t)).isSameAs(resqnet.decision.TeamType.class.getField(t.name()).get(null));
        }
    }

    @Test
    void teamStatusesMatchTheIdlEnumByName() throws Exception {
        assertThat(idlEnumeratorCount(resqnet.decision.TeamState.class)).isEqualTo(TeamStatus.values().length);
        for (TeamStatus s : TeamStatus.values()) {
            assertThat(IdlMapping.toIdl(s)).isSameAs(resqnet.decision.TeamState.class.getField(s.name()).get(null));
        }
    }

    /** JacORB generates one {@code public static final int _NAME} constant per enumerator. */
    private static long idlEnumeratorCount(Class<?> idlEnum) {
        return Arrays.stream(idlEnum.getFields())
                .filter(f -> f.getName().startsWith("_") && f.getType() == int.class)
                .filter(f -> Modifier.isStatic(f.getModifiers()))
                .count();
    }
}
