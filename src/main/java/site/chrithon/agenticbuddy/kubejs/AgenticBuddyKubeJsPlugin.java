package site.chrithon.agenticbuddy.kubejs;

import dev.latvian.mods.kubejs.plugin.KubeJSPlugin;
import dev.latvian.mods.kubejs.script.BindingRegistry;
import dev.latvian.mods.kubejs.script.ScriptManager;
import dev.latvian.mods.kubejs.script.ScriptType;
import site.chrithon.agenticbuddy.skill.BuiltinSkillCatalog;
import site.chrithon.agenticbuddy.skill.SkillModuleRegistry;

public class AgenticBuddyKubeJsPlugin implements KubeJSPlugin {
    private static final AgenticBuddyKubeJsBridge BRIDGE = new AgenticBuddyKubeJsBridge();

    @Override
    public void registerBindings(BindingRegistry registry) {
        if (registry.type() == ScriptType.STARTUP) {
            registry.add("AgenticBuddy", BRIDGE);
        }
    }

    @Override
    public void beforeScriptsLoaded(ScriptManager manager) {
        if (manager.scriptType == ScriptType.STARTUP) {
            SkillModuleRegistry.clear();
            BuiltinSkillCatalog.registerAll();
        }
    }
}
