import test from 'node:test';
import assert from 'node:assert/strict';
import { parseQrPayload } from './qrParser.ts';

test('parses standard WPA Wi-Fi QR code with escaped characters', () => {
  const res = parseQrPayload('WIFI:T:WPA;S:Office\\;Main;P:pass\\:123\\;;H:true;;');
  assert.equal(res.kind, 'WIFI_CONFIG');
  if (res.kind === 'WIFI_CONFIG') {
    assert.equal(res.ssid, 'Office;Main');
    assert.equal(res.security, 'WPA');
    assert.equal(res.password, 'pass:123;');
    assert.equal(res.hidden, true);
  }
});

test('parses open Wi-Fi QR code without password', () => {
  const res = parseQrPayload('WIFI:T:nopass;S:GuestRoom;;');
  assert.equal(res.kind, 'WIFI_CONFIG');
  if (res.kind === 'WIFI_CONFIG') {
    assert.equal(res.ssid, 'GuestRoom');
    assert.equal(res.security, 'nopass');
    assert.equal(res.password, '');
  }
});

test('parses shreecast://pair direct TV pairing URI', () => {
  const res = parseQrPayload(
    'shreecast://pair?ip=192.168.1.45&port=1932&name=%5BLG%5D%20webOS%20TV&udn=uuid:lg-1234'
  );
  assert.equal(res.kind, 'TV_PAIRING');
  if (res.kind === 'TV_PAIRING') {
    assert.equal(res.ipAddress, '192.168.1.45');
    assert.equal(res.port, 1932);
    assert.equal(res.friendlyName, '[LG] webOS TV');
    assert.equal(res.udn, 'uuid:lg-1234');
  }
});

test('parses UPnP MediaRenderer HTTP descriptor URL', () => {
  const res = parseQrPayload('http://192.168.0.22:1940/MediaRenderer.xml');
  assert.equal(res.kind, 'TV_PAIRING');
  if (res.kind === 'TV_PAIRING') {
    assert.equal(res.ipAddress, '192.168.0.22');
    assert.equal(res.port, 1940);
    assert.equal(res.descriptorUrl, 'http://192.168.0.22:1940/MediaRenderer.xml');
  }
});

test('parses JSON and bare IP:port direct TV pairing codes', () => {
  const jsonRes = parseQrPayload('{"ip":"10.0.0.15","port":8008,"name":"Studio TV"}');
  assert.equal(jsonRes.kind, 'TV_PAIRING');
  if (jsonRes.kind === 'TV_PAIRING') {
    assert.equal(jsonRes.ipAddress, '10.0.0.15');
    assert.equal(jsonRes.port, 8008);
    assert.equal(jsonRes.friendlyName, 'Studio TV');
  }

  const bareRes = parseQrPayload('192.168.1.99:1452');
  assert.equal(bareRes.kind, 'TV_PAIRING');
  if (bareRes.kind === 'TV_PAIRING') {
    assert.equal(bareRes.ipAddress, '192.168.1.99');
    assert.equal(bareRes.port, 1452);
  }
});

test('rejects empty or invalid QR payload cleanly', () => {
  assert.equal(parseQrPayload('').kind, 'INVALID');
  assert.equal(parseQrPayload('WIFI:T:WPA;P:secret;;').kind, 'INVALID');
  assert.equal(parseQrPayload('hello world').kind, 'INVALID');
});
