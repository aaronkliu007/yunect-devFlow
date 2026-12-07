import { beforeEach,describe,expect,it,vi } from 'vitest'
import { readMsgFlowRecovery,saveMsgFlowRecovery,clearMsgFlowRecovery } from '../src/msgFlowRecovery'
const record={tenant:'team',project:'project',id:'11111111-1111-4111-8111-111111111111'}
beforeEach(()=>sessionStorage.clear())
describe('discussion handoff recovery storage',()=>{
 it('stores only a validated item locator and survives reload',()=>{expect(saveMsgFlowRecovery(record)).toBe(true);expect(readMsgFlowRecovery()).toEqual(record);const raw=sessionStorage.getItem('devflow:msgflow-handoff-recovery')!;expect(JSON.parse(raw)).toEqual(record);expect(raw).not.toContain('secret');expect(raw).not.toContain('discussion')})
 it('does not overwrite a different unfinished request',()=>{expect(saveMsgFlowRecovery(record)).toBe(true);expect(saveMsgFlowRecovery({...record,id:'22222222-2222-4222-8222-222222222222'})).toBe(false);expect(readMsgFlowRecovery()).toEqual(record)})
 it('rejects malformed or additional data and clears only the matching locator',()=>{expect(saveMsgFlowRecovery({...record,project:'../private'})).toBe(false);sessionStorage.setItem('devflow:msgflow-handoff-recovery',JSON.stringify({...record,secret:'never store'}));expect(readMsgFlowRecovery()).toBeNull();sessionStorage.clear();expect(saveMsgFlowRecovery(record)).toBe(true);expect(clearMsgFlowRecovery({...record,tenant:'other'})).toBe(false);expect(readMsgFlowRecovery()).toEqual(record);expect(clearMsgFlowRecovery(record)).toBe(true);expect(readMsgFlowRecovery()).toBeNull()})
 it('fails safely when browser storage is unavailable',()=>{vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw Error('unavailable')});expect(saveMsgFlowRecovery(record)).toBe(false);vi.restoreAllMocks()})
})
