import * as rt from "../lib/runtime";
const { fmt, fmtDeep } = rt;

export default {
  event: "message",
  customId: "",
  async run(ctx: any) {
    rt.vars.set("user", "xp", ctx.user && ctx.user.id, rt.num(rt.vars.get("user", "xp", ctx.user && ctx.user.id)) + rt.num(fmt(ctx, "5")));
  },
};
