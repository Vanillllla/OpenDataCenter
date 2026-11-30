# 0.6.4.3 — rack face relief

**Статус / Status (0.6.4.16-alpha):** игровые проверки пройдённых обновлений подтверждены владельцем проекта / gameplay checks for completed updates confirmed by the project owner. Отметки не являются новым независимым прогоном / not a new independent test run.

- [x] Check all 9 chassis (empty and ready), all 10 switches, standard/glass/test 4U and 9U, all four facings, bridge-spanning modules.
- [x] Click front and raised edges from above/below/side angles, with empty/occupied hand; click gaps and frame; confirm no neighboring item removed. Sneak + RMB remains server-authoritative. Verify empty bay insertion and switch UI.
- [x] Compare original full-resolution world art with generated 16x16 inventory art; check first/third person, ground and all GUI scales, mipmaps. Ensure the closed glass door clears the relief; patch leads and rear power/liquid lines unchanged.
- Generated icons live under build/generated/odc-icons and are packaged by processResources. The original PNGs remain editable; rebuild to regenerate derivatives.
