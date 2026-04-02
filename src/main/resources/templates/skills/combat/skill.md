id: combat
version: 1.0.0
extends: builtin:combat
prerequisites:
  - core
entry: skill.js
title: 战斗技能
summary: 基于内置 combat 技能扩展护主、防御、武器偏好与盾牌策略。
tools:
  - combat_defend_owner
  - combat_set_weapon_mode
  - combat_set_shield
config:
  weapon_mode: melee
  shield_enabled: true
