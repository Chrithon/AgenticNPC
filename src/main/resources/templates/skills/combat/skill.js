AgenticBuddy.registerBuiltinSkill("combat", {
  title: "战斗技能",
  buildPlan(ctx) {
    if (ctx.intent === "defend_owner") {
      return [
        { action: "equip_best_weapon" },
        { action: "defend_owner" }
      ]
    }
    return []
  }
})
