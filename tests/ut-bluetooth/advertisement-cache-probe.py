import dbus,dbus.service,dbus.mainloop.glib
from gi.repository import GLib
from collections import deque
dbus.mainloop.glib.DBusGMainLoop(set_as_default=True)
bus=dbus.SystemBus(); loop=GLib.MainLoop()
manager=dbus.Interface(bus.get_object('org.bluez','/org/bluez/hci0'),'org.bluez.LEAdvertisingManager1')
cases=deque([('empty-first',{}),('empty-repeat',{}),('name-first',{'LocalName':dbus.String('Pebble test')}),('name-repeat',{'LocalName':dbus.String('Pebble test')}),('empty-after-name',{}),('empty-repeat-again',{}),('flags',{'Discoverable':dbus.Boolean(False)}),('empty-after-flags',{})])
class Adv(dbus.service.Object):
 def __init__(self):
  self.path='/io/rebble/advprobe'; self.props={}; super().__init__(bus,self.path)
 @dbus.service.method('org.freedesktop.DBus.Properties',in_signature='s',out_signature='a{sv}')
 def GetAll(self,interface): return self.props
 @dbus.service.method('org.bluez.LEAdvertisement1',in_signature='',out_signature='')
 def Release(self): print('Release',flush=True)
a=Adv()
def next_case():
 if not cases: loop.quit();return False
 name,extra=cases.popleft(); a.props={'Type':dbus.String('peripheral'),**extra}
 def success():
  print(name,'SUCCESS',flush=True); GLib.timeout_add(1500,finish)
 def finish():
  try:manager.UnregisterAdvertisement(a.path)
  except Exception as e:print(e,flush=True)
  GLib.timeout_add(500,next_case);return False
 def error(e):
  print(name,'FAIL',e,flush=True);GLib.timeout_add(500,next_case)
 manager.RegisterAdvertisement(a.path,dbus.Dictionary({},signature='sv'),reply_handler=success,error_handler=error)
 return False
GLib.idle_add(next_case);loop.run()
