class Route:
    def __init__(self, method, path, **kw):
        self.method = method
        self.path = path
        self.kw = kw


class HTTP:
    def __init__(self, sent):
        self.sent = sent

    async def request(self, route, json=None):
        self.sent.append((route.method, route.path, route.kw, json))
        return {"id": "9", "channel_id": str(route.kw.get("channel_id", ""))}
