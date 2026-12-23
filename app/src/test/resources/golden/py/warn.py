import bf_runtime as rt

fmt = rt.fmt
fmt_deep = rt.fmt_deep

OPTIONS = [{"name": "user", "type": "user"}]

DATA = {
    "name": "warn",
    "description": "Warn a member",
    "options": [
        {"name": "user", "description": "Who", "type": 6, "required": True}
    ],
}


async def run(ctx):
    await ctx.send({"content": __import__("random").choice([fmt(ctx, "Heads"), fmt(ctx, "Tails")])}, None)
    await __import__("asyncio").sleep(1)
    if ctx.ids.get("user"): rt.vars.set("user", "warnings", ctx.ids.get("user"), rt.num(rt.vars.get("user", "warnings", ctx.ids.get("user"))) + rt.num(fmt(ctx, "1")))
    await ctx.send({"content": fmt(ctx, "Warned {opt.user}")}, None)
