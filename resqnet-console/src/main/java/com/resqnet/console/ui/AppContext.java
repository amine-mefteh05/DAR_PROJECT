package com.resqnet.console.ui;

import com.resqnet.console.ConsoleConfig;
import com.resqnet.console.service.Backend;
import com.resqnet.console.service.ConsoleState;
import com.resqnet.console.ui.map.MapIcons;

/** Dependencies shared by every page. */
public record AppContext(Backend backend, ConsoleState state, Shell shell, ConsoleConfig config, MapIcons mapIcons) {
}
