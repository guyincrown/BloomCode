class CommandTree:
    def __init__(self, client):
        self.client = client
        client.commands = {}

    def command(self, name, description):
        def add(fn):
            self.client.commands[name] = fn
            return fn
        return add

    async def sync(self):
        pass
