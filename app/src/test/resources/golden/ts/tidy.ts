import * as rt from "../lib/runtime";
const { fmt, fmtDeep } = rt;

export default {
  prefix: "tidy",
  options: [],
  async run(ctx: any) {
    if (ctx.kind === "message") await ctx.raw.react(fmt(ctx, "👍"));
    if (ctx.kind === "message") await ctx.raw.delete();
  },
};
