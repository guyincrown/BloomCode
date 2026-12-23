import * as rt from "../lib/runtime";
const { fmt, fmtDeep } = rt;

export default {
  options: [{ name: "user", type: "user" }],
  data: {
    name: "warn",
    description: "Warn a member",
    options: [
      { name: "user", description: "Who", type: 6, required: true }
    ],
  },
  async run(ctx: any) {
    await ctx.send({ content: [fmt(ctx, "Heads"), fmt(ctx, "Tails")][Math.floor(Math.random() * [fmt(ctx, "Heads"), fmt(ctx, "Tails")].length)] }, undefined);
    await new Promise((r) => setTimeout(r, 1000));
    if (ctx.ids["user"]) rt.vars.set("user", "warnings", ctx.ids["user"], rt.num(rt.vars.get("user", "warnings", ctx.ids["user"])) + rt.num(fmt(ctx, "1")));
    await ctx.send({ content: fmt(ctx, "Warned {opt.user}") }, undefined);
  },
};
