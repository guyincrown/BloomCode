class _Part:
    def __init__(self, *items, **kw):
        self.items = list(items)
        self.kw = kw


class View(_Part):
    def add_item(self, item):
        self.items.append(item)


class LayoutView(View):
    pass


class Container(_Part):
    pass


class TextDisplay(_Part):
    pass


class Separator(_Part):
    pass


class Button(_Part):
    pass
