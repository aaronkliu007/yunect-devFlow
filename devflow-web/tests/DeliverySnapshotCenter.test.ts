import {fireEvent,render,screen} from '@testing-library/vue'
import {expect,it} from 'vitest'
import DeliverySnapshotCenter from '../src/components/DeliverySnapshotCenter.vue'
it('switches snapshot types in one entry',async()=>{render(DeliverySnapshotCenter,{props:{accessToken:'token',active:true,capacityEnabled:true,weeklyEnabled:true}});expect(screen.getByRole('region',{name:'容量事实快照汇总'})).toBeVisible();await fireEvent.update(screen.getByLabelText('快照类型'),'weekly');expect(screen.getByRole('region',{name:'周报快照汇总'})).toBeVisible()})
